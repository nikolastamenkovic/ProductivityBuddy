package com.example.productivitybuddy.service;

import com.example.productivitybuddy.AppConfig;
import javafx.application.Platform;
import lombok.Getter;
import lombok.Setter;
import oshi.SystemInfo;
import oshi.software.os.OSProcess;
import oshi.software.os.OperatingSystem;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class ProcessScannerService {

    private static final ProcessScannerService INSTANCE = new ProcessScannerService();

    public static ProcessScannerService getInstance() {
        return INSTANCE;
    }

    private final ForkJoinPool forkJoinPool;
    private final OperatingSystem os;
    @Getter
    private final long totalMemoryBytes;
    private final Map<Long, OSProcess> previousSnapshots;
    private Thread scannerThread;
    private volatile boolean running;
    @Setter
    private Runnable onScanComplete;
    @Setter
    private Consumer<Exception> onError;

    private ProcessScannerService() {
        this.forkJoinPool = new ForkJoinPool();
        SystemInfo si = new SystemInfo();
        this.os = si.getOperatingSystem();
        this.totalMemoryBytes = si.getHardware().getMemory().getTotal();
        this.previousSnapshots = new ConcurrentHashMap<>();
    }

    public void start() {
        if (running) return;

        running = true;
        scannerThread = new Thread(() -> {
            while (running) {
                try {
                    scan("");
                } catch (Exception e) {
                    if (onError != null) {
                        Platform.runLater(() -> onError.accept(e));
                    }
                }
                try {
                    synchronized (this) {
                        if (running)
                            this.wait(AppConfig.getInstance().getMonitorInterval().get());
                    }
                } catch (InterruptedException ignored) {}
            }
        });
        scannerThread.start();
    }

    public void stop() {
        if (!running) return;
        running = false;
        synchronized (this) {
            this.notify();
        }

        try {
            scannerThread.join();
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        forkJoinPool.shutdown();
    }

    private void scan(String filter) {
        List<OSProcess> currentProcesses = os.getProcesses();
        forkJoinPool.invoke(new ProcessWorker(currentProcesses, 0, currentProcesses.size(), 20, previousSnapshots, filter));
        Set<Long> pids = currentProcesses.stream().map(p -> (long) p.getProcessID()).collect(Collectors.toSet());
        previousSnapshots.keySet().retainAll(pids);
        ProcessStore.getInstance().cleanRunning(pids);
        AnalyticsService.getInstance().submitAggregate();
        if (onScanComplete != null) {
            Platform.runLater(onScanComplete);
        }
    }
}