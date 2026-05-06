package com.example.productivitybuddy.service;

import com.example.productivitybuddy.AppConfig;
import com.example.productivitybuddy.model.SavedProcessInfo;

import java.io.IOException;
import java.nio.file.*;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.function.Consumer;

import javafx.application.Platform;
import lombok.Setter;

public class WatcherService {

    private static final WatcherService INSTANCE = new WatcherService();

    public static WatcherService getInstance() {
        return INSTANCE;
    }

    private WatchService watchService;
    private Thread watcherThread;
    private final Object snapshotLock = new Object();
    private Map<String, SavedProcessInfo> lastSnapshot;
    @Setter
    private Consumer<Exception> onError;

    private WatcherService() {
        this.lastSnapshot = new HashMap<>();
    }

    public void updateSnapshot(List<SavedProcessInfo> data) {
        Map<String, SavedProcessInfo> snapshot = new HashMap<>();
        data.forEach(spi -> snapshot.put(spi.getName(), spi));
        synchronized (snapshotLock) {
            lastSnapshot = snapshot;
        }
    }

    public void loadChanges(Path mappingFile) throws Exception{
        try {
            List<SavedProcessInfo> newData = FileService.getInstance().loadMappingFile(mappingFile.toString()).get();
            List<Entry<SavedProcessInfo, SavedProcessInfo>> fileChanges = computeChanges(newData);
            if (!fileChanges.isEmpty()) {
                ProcessStore.getInstance().updateLiveFromFile(fileChanges);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public List<Entry<SavedProcessInfo, SavedProcessInfo>> computeChanges(List<SavedProcessInfo> newData) {
        List<Entry<SavedProcessInfo, SavedProcessInfo>> changes = new ArrayList<>();
        Map<String, SavedProcessInfo> newSnapshot = new HashMap<>();

        synchronized (snapshotLock) {
            for (SavedProcessInfo current : newData) {
                if (current == null || current.getName() == null || current.getTotalTimeSeconds() < 100) {
                    continue;
                }
                newSnapshot.put(current.getName(), current);
                SavedProcessInfo previous = lastSnapshot.get(current.getName());
                if (previous == null
                    || !Objects.equals(previous.getAliasName(), current.getAliasName())
                    || !Objects.equals(previous.getCategory(), current.getCategory())
                    || previous.isTrackingFreezed() != current.isTrackingFreezed()
                    || previous.getTotalTimeSeconds() != current.getTotalTimeSeconds()) {
                    changes.add(new SimpleEntry<>(previous, current));
                }
            }

            for (Entry<String, SavedProcessInfo> oldEntry : lastSnapshot.entrySet()) {
                if (!newSnapshot.containsKey(oldEntry.getKey())) {
                    changes.add(new SimpleEntry<>(oldEntry.getValue(), null));
                }
            }

            lastSnapshot = newSnapshot;
        }
        return changes;
    }

    public void start() throws Exception {
        Path mappingFile = Paths.get(AppConfig.getInstance().getMappingFile());

        loadChanges(mappingFile);

        watchService = FileSystems.getDefault().newWatchService();
        Path dir = mappingFile.getParent() != null ? mappingFile.getParent() : Paths.get(".");
        dir.register(watchService, StandardWatchEventKinds.ENTRY_MODIFY);

        watcherThread = new Thread(() -> {
                while (true) {
                    WatchKey key;
                    try {
                        key = watchService.take();
                    } catch (ClosedWatchServiceException | InterruptedException e) {
                        return;
                    }

                    for (WatchEvent<?> event : key.pollEvents()) {
                        WatchEvent.Kind<?> kind = event.kind();

                        if (kind == StandardWatchEventKinds.OVERFLOW) {
                            continue;
                        }

                        WatchEvent<Path> ev = (WatchEvent<Path>) event;
                        Path changedFile = ev.context();

                        if (!changedFile.endsWith(mappingFile.getFileName())) continue;

                        try {
                            loadChanges(mappingFile);
                        } catch (Exception e) {
                            if (onError != null) {
                                Platform.runLater(() -> onError.accept(e));
                            }
                        }
                    }

                    boolean valid = key.reset();
                    if (!valid) {
                        break;
                    }
                }
        });
        watcherThread.start();
    }

    public void stop() throws IOException {
        if (watchService != null) watchService.close();
        try {
            if (watcherThread != null) watcherThread.join();
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }
}