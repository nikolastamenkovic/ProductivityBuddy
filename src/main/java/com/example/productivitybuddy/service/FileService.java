package com.example.productivitybuddy.service;

import com.example.productivitybuddy.model.ProcessInfoJson;
import com.example.productivitybuddy.model.SavedProcessInfo;
import com.google.gson.Gson;

import com.example.productivitybuddy.model.ProcessInfo;

import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.Instant;
import java.util.List;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public class FileService {

    private static final FileService INSTANCE = new FileService();

    public static FileService getInstance() {
        return INSTANCE;
    }

    private final ExecutorService executor;

    private FileService() {
        executor = Executors.newSingleThreadExecutor();
    }

    public Future<List<SavedProcessInfo>> loadMappingFile(String path) {
        return executor.submit(() -> {
            try (FileReader reader = new FileReader(path)) {
                ProcessInfoJson json = new Gson().fromJson(reader, ProcessInfoJson.class);
                if (json != null && json.getProcesses() != null) {
                    return json.getProcesses();
                }
                throw new RuntimeException("Invalid mapping file format");
            } catch (FileNotFoundException e) {
                throw new RuntimeException(e);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
    }

    public Future<?> saveMappingFile(String path) {
        return executor.submit(() -> {
            ProcessInfoJson json = new ProcessInfoJson();
            List<SavedProcessInfo> processData = ProcessStore.getInstance().buildProcessInfo();
            json.setProcesses(processData);
            WatcherService.getInstance().updateSnapshot(processData);
            try (FileWriter writer = new FileWriter(path)) {
                new Gson().toJson(json, writer);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
    }

    public void saveSnapshot() {
        executor.submit(() -> {
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd_HH_mm_ss_SSS"));
            String filename = "snapshot_" + timestamp + ".csv";
            String rowTimestamp = Instant.now().toString();

            try (PrintWriter writer = new PrintWriter(new FileWriter(filename))) {
                writer.println("timestamp,pid,process_name,cpu_usage,ram_usage,category,alias_name");

                for (ProcessInfo p : ProcessStore.getInstance().getAllRunning()) {
                    synchronized (p) {
                        if (p.getCpuUsage() <= 1) continue;
                        writer.printf("%s,%d,%s,%.1f,%d,%s,%s%n",
                            rowTimestamp,
                            p.getPid(),
                            p.getName(),
                            p.getCpuUsage(),
                            p.getRamBytes() / (1024 * 1024),
                            p.getCategory(),
                            p.getAlias() != null ? p.getAlias() : ""
                        );
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
    }

    public void stop() throws InterruptedException {
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
    }
}