package com.example.productivitybuddy.service;

import com.example.productivitybuddy.AppConfig;
import com.example.productivitybuddy.model.Category;
import com.example.productivitybuddy.model.ProcessInfo;
import com.example.productivitybuddy.model.SavedProcessInfo;

import javafx.application.Platform;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class AnalyticsService {

    private static final AnalyticsService INSTANCE = new AnalyticsService();

    public static AnalyticsService getInstance() {
        return INSTANCE;
    }

    private final ScheduledExecutorService executor;

    private boolean warning15min;

    private AtomicBoolean pausedExecutor;

    private ScheduledFuture<?> scheduledSnapshotTask;

    @Getter
    private volatile Map<Category, Long> categoryTotals;
    @Getter
    private volatile Map<Category, List<Entry<String, Long>>> top10PerCategory;

    @Setter
    private Runnable onAggregateComplete;
    @Setter
    private Consumer<Exception> onError;

    private AnalyticsService() {
        executor = Executors.newSingleThreadScheduledExecutor();
        categoryTotals = new EnumMap<>(Category.class);
        top10PerCategory = new EnumMap<>(Category.class);
        warning15min = true;
        pausedExecutor = new AtomicBoolean(false);
    }

    public void start() {
        int snapshotInterval = AppConfig.getInstance().getSnapshotInterval();
        scheduledSnapshotTask = executor.scheduleAtFixedRate(
            () -> {
                    if (!pausedExecutor.get()) FileService.getInstance().saveSnapshot();
                },
            snapshotInterval, snapshotInterval, TimeUnit.SECONDS
        );
        for (String fixedTime : AppConfig.getInstance().getSnapshotFixedTimes()) {
            scheduleFixedSnapshot(fixedTime);
        }
    }

    public void toggleExecutor() {
        pausedExecutor.set(!pausedExecutor.get());
    }

    public void resetFixedRateSnapshot(){
        int snapshotInterval = AppConfig.getInstance().getSnapshotInterval();
        scheduledSnapshotTask.cancel(false);
        scheduledSnapshotTask =  executor.scheduleAtFixedRate(
                () -> {
                    if (!pausedExecutor.get()) FileService.getInstance().saveSnapshot();
                },
                snapshotInterval, snapshotInterval, TimeUnit.SECONDS
        );
    }

    private void scheduleFixedSnapshot(String timeStr) {
        long delay = ChronoUnit.SECONDS.between(LocalTime.now(), LocalTime.parse(timeStr));
        if (delay <= 0) delay += 86400;
        executor.schedule(() -> {
            if (!pausedExecutor.get()) FileService.getInstance().saveSnapshot();
            scheduleFixedSnapshot(timeStr);
        }, delay, TimeUnit.SECONDS);
    }

    public void submitAggregate() {
        executor.submit(() -> {
            try {
                aggregate();
                if (onAggregateComplete != null) {
                    Platform.runLater(onAggregateComplete);
                }
            } catch (Exception e) {
                if (onError != null) {
                    Platform.runLater(() -> onError.accept(e));
                }
            }
        });
    }

    private void aggregate() {
        Map<String, Long> processTimes = new HashMap<>();
        Map<String, Category> processCategories = new HashMap<>();

        for (SavedProcessInfo spi : ProcessStore.getInstance().getAllSaved()) {
            Category cat = spi.getCategory() != null ? spi.getCategory() : Category.UNCATEGORIZED;
            processTimes.put(spi.getName(), spi.getTotalTimeSeconds());
            processCategories.put(spi.getName(), cat);
        }

        for (ProcessInfo p : ProcessStore.getInstance().getAllRunning()) {
            long sessionTime;
            Category cat;
            synchronized (p) {
                sessionTime = p.getSessionTimeSeconds();
                cat = p.getCategory();
            }
            processTimes.merge(p.getName(), sessionTime, Long::sum);
            processCategories.put(p.getName(), cat);
        }

        Map<Category, Long> newTotals = new EnumMap<>(Category.class);
        Map<Category, Map<String, Long>> categoryProcessTimes = new EnumMap<>(Category.class);
        for (Category c : Category.values()) {
            newTotals.put(c, 0L);
            categoryProcessTimes.put(c, new HashMap<>());
        }

        for (Entry<String, Long> entry : processTimes.entrySet()) {
            Category cat = processCategories.get(entry.getKey());
            if (cat == Category.UNCATEGORIZED) continue;
            newTotals.merge(cat, entry.getValue(), Long::sum);
            categoryProcessTimes.get(cat).put(entry.getKey(), entry.getValue());
        }

        Map<Category, List<Entry<String, Long>>> newTop10 = new EnumMap<>(Category.class);
        for (Category c : Category.values()) {
            List<Entry<String, Long>> sorted = categoryProcessTimes.get(c).entrySet().stream()
                .sorted(Entry.<String, Long>comparingByValue().reversed())
                .limit(10)
                .toList();
            newTop10.put(c, sorted);
        }
        categoryTotals = Collections.unmodifiableMap(newTotals);
        top10PerCategory = Collections.unmodifiableMap(newTop10);

        if (warning15min && categoryTotals.get(Category.FUN) > 900) {
            Platform.runLater(() -> onError.accept(new Exception("Vrati se na posao.")));
            warning15min = false;
        }
    }

    public void stop() {
        executor.shutdownNow();
    }
}