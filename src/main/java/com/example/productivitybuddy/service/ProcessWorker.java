package com.example.productivitybuddy.service;

import com.example.productivitybuddy.model.ProcessInfo;
import oshi.software.os.OSProcess;

import java.util.List;
import java.util.Map;
import java.util.concurrent.RecursiveAction;

public class ProcessWorker extends RecursiveAction {

    private final int start, end;
    private final int LIMIT;
    private final List<OSProcess> processHandles;
    private final Map<Long, OSProcess> previousSnapshots;
    private final String filter;

    public ProcessWorker(List<OSProcess> processHandles, int start, int end, int limit, Map<Long, OSProcess> previousSnapshots, String filter) {
        this.processHandles = processHandles;
        this.start = start;
        this.end = end;
        this.LIMIT = limit;
        this.previousSnapshots = previousSnapshots;
        this.filter = filter;
    }

    @Override
    protected void compute() {
        if (end - start <= LIMIT) {
            for (int i = start; i < end; i++) {
                try {
                    OSProcess process = processHandles.get(i);
                    if (!process.getName().startsWith(filter)) continue;
                    long pid = process.getProcessID();
                    String name = process.getName();
                    long startTime = process.getStartTime();
                    double cpuUsage;
                    long ramBytes;
                    try {
                        OSProcess prior = previousSnapshots.get(pid);
                        cpuUsage = prior != null ? process.getProcessCpuLoadBetweenTicks(prior) * 100.0 : 0.0;
                        ramBytes = process.getResidentSetSize();
                    } catch (Exception e) {
                        cpuUsage = 0.0;
                        ramBytes = 0;
                    }
                    previousSnapshots.put(pid, process);

                    ProcessInfo runningProcess = ProcessStore.getInstance().getByPid(pid);
                    if (runningProcess == null) {
                        ProcessInfo processInfo = new ProcessInfo(pid, name, startTime);
                        processInfo.setCpuUsage(cpuUsage);
                        processInfo.setRamBytes(ramBytes);
                        ProcessStore.getInstance().addProcess(processInfo);
                        continue;
                    }

                    if (!(runningProcess.getName().equals(name) && runningProcess.getStartTime() == startTime)) {
                        ProcessStore.getInstance().removeProcess(pid);
                        ProcessInfo processInfo = new ProcessInfo(pid, name, startTime);
                        processInfo.setCpuUsage(cpuUsage);
                        processInfo.setRamBytes(ramBytes);
                        ProcessStore.getInstance().addProcess(processInfo);
                        continue;
                    }

                    synchronized (runningProcess) {
                        long currentTime = System.currentTimeMillis();
                        long lastSeenTimestamp = runningProcess.getLastSeenTimestamp();
                        runningProcess.setLastSeenTimestamp(currentTime);

                        if (runningProcess.isTrackingFrozen()) continue;

                        runningProcess.setCpuUsage(cpuUsage);
                        runningProcess.setRamBytes(ramBytes);

                        runningProcess.setSessionTimeSeconds(runningProcess.getSessionTimeSeconds() + (currentTime - lastSeenTimestamp) / 1000);
                    }
                } catch (Exception ignored) {}
            }
        } else {
            int mid = start + (end - start) / 2;
            invokeAll(
                new ProcessWorker(processHandles, start, mid, LIMIT, previousSnapshots, this.filter),
                new ProcessWorker(processHandles, mid, end, LIMIT, previousSnapshots, this.filter)
            );
        }
    }
}