package com.example.productivitybuddy;

import lombok.Getter;
import lombok.Setter;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

@Getter
public class AppConfig {

    private static final AppConfig INSTANCE = new AppConfig();

    public static AppConfig getInstance() {
        return INSTANCE;
    }

    private AtomicInteger monitorInterval;
    private final String mappingFile;
    private final int snapshotInterval;
    private final List<String> snapshotFixedTimes;

    private AppConfig() {
        Properties props = new Properties();

        try (InputStream in = getClass().getResourceAsStream("/config.properties")) {
            props.load(in);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        monitorInterval = new AtomicInteger(Integer.parseInt(props.getProperty("monitor.interval")));
        mappingFile = props.getProperty("mapping.file");
        snapshotInterval = Integer.parseInt(props.getProperty("snapshot.interval"));

        snapshotFixedTimes = new ArrayList<>();
        int i = 1;
        while (props.containsKey("snapshot.fixed_time_" + i)) {
            snapshotFixedTimes.add(props.getProperty("snapshot.fixed_time_" + i));
            i++;
        }
    }
}
