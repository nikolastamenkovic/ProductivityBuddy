package com.example.productivitybuddy;

import com.example.productivitybuddy.controller.Controller;
import com.example.productivitybuddy.service.AnalyticsService;
import com.example.productivitybuddy.service.FileService;
import com.example.productivitybuddy.service.ProcessScannerService;
import com.example.productivitybuddy.service.WatcherService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.application.Platform;

import java.io.IOException;

public class ProductivityBuddyApp extends Application {

    private Controller controller;

    @Override
    public void start(Stage stage) throws IOException {
        try {
            WatcherService.getInstance().start();
        } catch (Exception ignored) {
        }

        FXMLLoader loader = new FXMLLoader(getClass().getResource("view.fxml"));
        Scene scene = new Scene(loader.load());
        controller = loader.getController();

        ProcessScannerService.getInstance().setOnScanComplete(controller::refreshTable);
        AnalyticsService.getInstance().setOnAggregateComplete(controller::refreshMainChart);
        ProcessScannerService.getInstance().setOnError(controller::showError);
        WatcherService.getInstance().setOnError(controller::showError);
        AnalyticsService.getInstance().setOnError(controller::showError);

        ProcessScannerService.getInstance().start();
        AnalyticsService.getInstance().start();

        stage.setTitle("Productivity Buddy");
        stage.setScene(scene);
        stage.setOnCloseRequest(e -> Platform.exit());
        stage.show();
    }

    @Override
    public void stop() {
        String mappingFilePath = AppConfig.getInstance().getMappingFile();

        ProcessScannerService.getInstance().stop();

        try {
            WatcherService.getInstance().stop();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        AnalyticsService.getInstance().stop();

        try {
            FileService.getInstance().saveMappingFile(mappingFilePath).get();
            FileService.getInstance().stop();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}