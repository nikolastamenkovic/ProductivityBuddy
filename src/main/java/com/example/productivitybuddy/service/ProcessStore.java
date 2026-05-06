package com.example.productivitybuddy.service;

import com.example.productivitybuddy.model.Category;
import com.example.productivitybuddy.model.ProcessInfo;
import com.example.productivitybuddy.model.SavedProcessInfo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ProcessStore {

    private static final ProcessStore INSTANCE = new ProcessStore();

    public static ProcessStore getInstance() {
        return INSTANCE;
    }

    private final ConcurrentHashMap<Long, ProcessInfo> runningProcesses;
    private final ConcurrentHashMap<String, SavedProcessInfo> savedProcessData;

    private ProcessStore() {
        this.runningProcesses = new ConcurrentHashMap<>();
        this.savedProcessData = new ConcurrentHashMap<>();
    }

    public void updateLiveFromFile(List<Entry<SavedProcessInfo, SavedProcessInfo>> changes) {
        for (Entry<SavedProcessInfo, SavedProcessInfo> change : changes) {
            SavedProcessInfo previous = change.getKey();
            SavedProcessInfo current = change.getValue();

            if (current == null) {
                if (previous == null || previous.getName() == null) {
                    continue;
                }

                savedProcessData.remove(previous.getName());
                runningProcesses.values().stream()
                    .filter(p -> previous.getName().equals(p.getName()))
                    .forEach(p -> {
                        synchronized (p) {
                            p.setAlias(p.getName());
                            p.setCategory(Category.UNCATEGORIZED);
                            p.setTrackingFrozen(false);
                            p.setTotalTimeSeconds(0);
                            p.setSessionTimeSeconds(0);
                            p.setLastSeenTimestamp(System.currentTimeMillis());
                        }
                    });
                continue;
            }

            boolean aliasChanged = previous == null || !Objects.equals(previous.getAliasName(), current.getAliasName());
            boolean categoryChanged = previous == null || !Objects.equals(previous.getCategory(), current.getCategory());
            boolean freezeChanged = previous == null || previous.isTrackingFreezed() != current.isTrackingFreezed();
            boolean timeChanged = previous == null || previous.getTotalTimeSeconds() != current.getTotalTimeSeconds();

            SavedProcessInfo saved = savedProcessData.get(current.getName());
            if (saved != null) {
                synchronized (saved) {
                    if (aliasChanged) saved.setAliasName(current.getAliasName());
                    if (categoryChanged) saved.setCategory(current.getCategory());
                    if (freezeChanged) saved.setTrackingFreezed(current.isTrackingFreezed());
                    if (timeChanged) saved.setTotalTimeSeconds(current.getTotalTimeSeconds());
                }
            } else {
                SavedProcessInfo newSaved = new SavedProcessInfo();
                newSaved.setName(current.getName());
                newSaved.setAliasName(current.getAliasName());
                newSaved.setCategory(current.getCategory());
                newSaved.setTrackingFreezed(current.isTrackingFreezed());
                newSaved.setTotalTimeSeconds(current.getTotalTimeSeconds());
                savedProcessData.put(current.getName(), newSaved);
            }

            runningProcesses.values().stream()
                .filter(p -> p.getName().equals(current.getName()))
                .forEach(p -> {
                    synchronized (p) {
                        if (aliasChanged) p.setAlias(current.getAliasName());
                        if (categoryChanged) p.setCategory(current.getCategory());
                        if (freezeChanged) p.setTrackingFrozen(current.isTrackingFreezed());
                        if (timeChanged) {
                            p.setTotalTimeSeconds(current.getTotalTimeSeconds());
                            p.setSessionTimeSeconds(0);
                        }
                    }
                });
        }
    }

    public void addProcess(ProcessInfo processInfo) {
        SavedProcessInfo saved = getSavedByName(processInfo.getName());
        if (saved != null) {
            synchronized (saved) {
                processInfo.setCategory(saved.getCategory());
                processInfo.setAlias(saved.getAliasName());
                processInfo.setTotalTimeSeconds(saved.getTotalTimeSeconds());
                processInfo.setTrackingFrozen(saved.isTrackingFreezed());
            }
        }
        runningProcesses.put(processInfo.getPid(), processInfo);
    }

    public void removeProcess(long pid) {
        ProcessInfo process = runningProcesses.get(pid);

        //ProcessInfo process = runningProcesses.remove(pid);
        if (process == null) return;

        process.setActive(false);

        Category cat;
        String alias;
        boolean frozen;
        long sessionTime;
        synchronized (process) {
            cat = process.getCategory();
            alias = process.getAlias();
            frozen = process.isTrackingFrozen();
            sessionTime = process.getSessionTimeSeconds();
        }

        if (cat == Category.UNCATEGORIZED && Objects.equals(alias, process.getName()) && !frozen) return;

        SavedProcessInfo spi = new SavedProcessInfo();
        spi.setName(process.getName());
        spi.setAliasName(alias);
        spi.setCategory(cat);
        spi.setTrackingFreezed(frozen);
        spi.setTotalTimeSeconds(sessionTime);
        savedProcessData.merge(process.getName(), spi, (existing, terminated) -> {
            existing.setTotalTimeSeconds(existing.getTotalTimeSeconds() + terminated.getTotalTimeSeconds());
            return existing;
        });
    }

    public void updateCategory(long pid, Category category) {
        ProcessInfo process = runningProcesses.get(pid);
        if (process == null) return;
        synchronized (process) {
            process.setCategory(category);
        }
        SavedProcessInfo saved = savedProcessData.get(process.getName());
        if (saved != null) {
            synchronized (saved) { saved.setCategory(category); }
        }
    }

    public void updateAlias(long pid, String alias) {
        ProcessInfo process = runningProcesses.get(pid);
        if (process == null) return;
        synchronized (process) {
            process.setAlias(alias);
        }
        SavedProcessInfo saved = savedProcessData.get(process.getName());
        if (saved != null) {
            synchronized (saved) { saved.setAliasName(alias); }
        }
    }

    public void updateTrackingFrozen(long pid, boolean frozen) {
        ProcessInfo process = runningProcesses.get(pid);
        if (process == null) return;
        synchronized (process) {
            process.setTrackingFrozen(frozen);
            if (!frozen) {
                process.setLastSeenTimestamp(System.currentTimeMillis());
            }
        }
        SavedProcessInfo saved = savedProcessData.get(process.getName());
        if (saved != null) {
            synchronized (saved) { saved.setTrackingFreezed(frozen); }
        }
    }

    public ProcessInfo getByPid(long pid) {
        return runningProcesses.get(pid);
    }

    public SavedProcessInfo getSavedByName(String name) {
        return savedProcessData.get(name);
    }

    public boolean isRunningByPid(long pid) {
        return runningProcesses.containsKey(pid);
    }

    public List<SavedProcessInfo> buildProcessInfo() {
        Map<String, SavedProcessInfo> snapshot = new HashMap<>();
        savedProcessData.forEach((name, saved) -> {
            if (saved.getCategory() == Category.UNCATEGORIZED
                    && Objects.equals(saved.getName(), saved.getAliasName())
                    && !saved.isTrackingFreezed()) return;
            SavedProcessInfo copy = new SavedProcessInfo();
            copy.setName(saved.getName());
            copy.setAliasName(saved.getAliasName());
            copy.setCategory(saved.getCategory());
            copy.setTrackingFreezed(saved.isTrackingFreezed());
            copy.setTotalTimeSeconds(saved.getTotalTimeSeconds());
            snapshot.put(name, copy);
        });
        runningProcesses.values().forEach(p -> {
            synchronized (p) {
                if (p.getCategory() == Category.UNCATEGORIZED
                        && Objects.equals(p.getAlias(), p.getName())
                        && !p.isTrackingFrozen()) return;
                SavedProcessInfo spi = snapshot.computeIfAbsent(p.getName(), name -> new SavedProcessInfo());
                spi.setName(p.getName());
                spi.setAliasName(p.getAlias());
                spi.setCategory(p.getCategory());
                spi.setTrackingFreezed(p.isTrackingFrozen());
                spi.setTotalTimeSeconds(spi.getTotalTimeSeconds() + p.getSessionTimeSeconds());
            }
        });
        return new ArrayList<>(snapshot.values());
    }

    public Collection<ProcessInfo> getAllRunning() {
        return runningProcesses.values();
    }

    public Collection<SavedProcessInfo> getAllSaved() {
        return savedProcessData.values();
    }

    public void cleanRunning(Set<Long> alivePids) {
        List<Long> deadPids = new ArrayList<>();
        for (Long pid : runningProcesses.keySet()) {
            if (!alivePids.contains(pid))
                deadPids.add(pid);
        }
        deadPids.forEach(this::removeProcess);
    }

}