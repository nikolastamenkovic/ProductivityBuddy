package com.example.productivitybuddy.model;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ProcessInfo {

    private final long pid;
    private final String name;
    private final long startTime;

    private volatile String alias;
    private volatile Category category;
    private volatile boolean trackingFrozen;

    private volatile long totalTimeSeconds;
    private volatile long sessionTimeSeconds;
    private volatile long lastSeenTimestamp;

    private volatile double cpuUsage;
    private volatile long ramBytes;

    private volatile boolean isActive;

    public ProcessInfo(long pid, String name, long startTime) {
        this.pid = pid;
        this.name = name;
        this.startTime = startTime;
        this.alias = name;
        this.category = Category.UNCATEGORIZED;
        this.trackingFrozen = false;
        this.totalTimeSeconds = 0;
        this.sessionTimeSeconds = 0;
        this.lastSeenTimestamp = System.currentTimeMillis();
        this.isActive = true;
    }
}
