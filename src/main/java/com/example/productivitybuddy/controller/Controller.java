package com.example.productivitybuddy.controller;

import com.example.productivitybuddy.AppConfig;
import com.example.productivitybuddy.model.Category;
import com.example.productivitybuddy.model.ProcessInfo;
import com.example.productivitybuddy.service.AnalyticsService;
import com.example.productivitybuddy.service.FileService;
import com.example.productivitybuddy.service.ProcessStore;
import com.example.productivitybuddy.service.ProcessScannerService;
import com.example.productivitybuddy.service.WatcherService;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.chart.PieChart;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

public class Controller {

    @FXML private TableView<ProcessInfo> processTable;
    @FXML private TableColumn<ProcessInfo, String> nameColumn;
    @FXML private TableColumn<ProcessInfo, String> categoryColumn;

    @FXML private VBox categoryLeftPanel;
    @FXML private Label categoryTitleLabel;
    @FXML private TableView<ProcessInfo> categoryTable;
    @FXML private TableColumn<ProcessInfo, String> catNameColumn;
    @FXML private TableColumn<ProcessInfo, String> catRamColumn;
    @FXML private TableColumn<ProcessInfo, String> catCpuColumn;
    @FXML private TableColumn<ProcessInfo, String> catTimeColumn;
    @FXML private Label categoryTotalTimeLabel;

    @FXML private VBox mainPanel;
    @FXML private PieChart categoryPieChart;
    @FXML private Label workTimeLabel;
    @FXML private Label funTimeLabel;
    @FXML private Label otherTimeLabel;
    @FXML private Label chartPlaceholderLabel;

    @FXML private VBox detailPanel;
    @FXML private Label processNameLabel;
    @FXML private Label processTotalTimeLabel;
    @FXML private Label ramLabel;
    @FXML private Label ramRankLabel;
    @FXML private Label cpuLabel;
    @FXML private Label cpuRankLabel;
    @FXML private Button freezeButton;
    @FXML private TextField aliasField;
    @FXML private ChoiceBox<Category> categoryChoiceBox;

    @FXML private VBox categoryRightPanel;
    @FXML private PieChart top10PieChart;

    @FXML private Button pauseSnapshotsButton;
    @FXML private Slider scanIntervalSlider;
    @FXML private TableColumn<ProcessInfo, String> efficiencyColumn;

    private final ObservableList<ProcessInfo> processList = FXCollections.observableArrayList();
    private final ObservableList<ProcessInfo> categoryProcessList = FXCollections.observableArrayList();

    private long selectedPid = -1;
    private Category selectedCategory = null;

    @FXML
    public void initialize() {
        scanIntervalSlider.setValue(AppConfig.getInstance().getMonitorInterval().get() / 1000.0);
        nameColumn.setCellValueFactory(cell -> {
            ProcessInfo p = cell.getValue();
            return new SimpleStringProperty(p.getAlias() != null && !p.getAlias().isEmpty() ? p.getAlias() : p.getName());
        });
        categoryColumn.setCellValueFactory(cell ->
            new SimpleStringProperty(cell.getValue().getCategory().toString()));

        efficiencyColumn.setCellValueFactory(cell -> {
            ProcessInfo p = cell.getValue();
            return new SimpleStringProperty(String.format("%.1f", (p.getTotalTimeSeconds() + p.getSessionTimeSeconds())/(p.getRamBytes()*1.0)));
        });

        processTable.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(ProcessInfo item, boolean empty) {
                super.updateItem(item, empty);
                if (item == null || empty) {
                    setStyle("");
                } else if (!item.isActive()) {
                    setStyle("-fx-background-color: #ff0000;");
                } else {
                    setStyle("");
                }
            }
        });
        processTable.setItems(processList);

        catNameColumn.setCellValueFactory(cell -> {
            ProcessInfo p = cell.getValue();
            return new SimpleStringProperty(p.getAlias() != null && !p.getAlias().isEmpty() ? p.getAlias() : p.getName());
        });
        catRamColumn.setCellValueFactory(cell ->
            new SimpleStringProperty(String.format("%.1f%%", ramPercent(cell.getValue()))));
        catCpuColumn.setCellValueFactory(cell ->
            new SimpleStringProperty(String.format("%.1f%%", cell.getValue().getCpuUsage())));
        catTimeColumn.setCellValueFactory(cell -> {
            ProcessInfo p = cell.getValue();
            return new SimpleStringProperty(formatTime(p.getTotalTimeSeconds() + p.getSessionTimeSeconds()));
        });
        categoryTable.setItems(categoryProcessList);

        categoryChoiceBox.setItems(FXCollections.observableArrayList(Category.values()));

        categoryPieChart.setAnimated(false);
        categoryPieChart.setLabelsVisible(false);
        top10PieChart.setAnimated(false);
        top10PieChart.setLabelsVisible(false);
        chartPlaceholderLabel.setVisible(true);
        chartPlaceholderLabel.setManaged(true);
    }

    public void refreshTable() {
        processList.setAll(new ArrayList<>(ProcessStore.getInstance().getAllRunning()));
        processTable.sort();
        if (detailPanel.isVisible() && selectedPid != -1) {
            updateDetailPanel();
        }
        if (categoryLeftPanel.isVisible() && selectedCategory != null) {
            updateCategoryView(selectedCategory);
        }
    }

    public void refreshMainChart() {
        Map<Category, Long> totals = AnalyticsService.getInstance().getCategoryTotals();

        Map<String, Long> data = new LinkedHashMap<>();
        for (Category c : new Category[]{Category.WORK, Category.FUN, Category.OTHER}) {
            long seconds = totals.getOrDefault(c, 0L);
            if (seconds > 0) data.put(c.toString(), seconds);
        }
        updatePieChart(categoryPieChart, data);
        chartPlaceholderLabel.setVisible(data.isEmpty());
        chartPlaceholderLabel.setManaged(data.isEmpty());

        workTimeLabel.setText("Work - " + formatTime(totals.getOrDefault(Category.WORK, 0L)));
        funTimeLabel.setText("Fun - " + formatTime(totals.getOrDefault(Category.FUN, 0L)));
        otherTimeLabel.setText("Other - " + formatTime(totals.getOrDefault(Category.OTHER, 0L)));
    }

    @FXML
    public void onProcessRowClicked(MouseEvent event) {
        ProcessInfo selected = processTable.getSelectionModel().getSelectedItem();

        if (selected == null) return;

        selectedPid = selected.getPid();
        showRightPanel(detailPanel);
        updateDetailPanel();
    }

    private void updateDetailPanel() {
        ProcessInfo p = ProcessStore.getInstance().getByPid(selectedPid);
        if (p == null) return;

        String alias;
        long totalTime;
        double ram, cpu;
        boolean frozen;
        Category cat;
        synchronized (p) {
            alias = p.getAlias() != null && !p.getAlias().isEmpty() ? p.getAlias() : p.getName();
            totalTime = p.getTotalTimeSeconds() + p.getSessionTimeSeconds();
            ram = ramPercent(p);
            cpu = p.getCpuUsage();
            frozen = p.isTrackingFrozen();
            cat = p.getCategory();
        }

        processNameLabel.setText(alias);
        processTotalTimeLabel.setText("Total time - " + formatTime(totalTime));
        ramLabel.setText(String.format("%.1f%%", ram));
        cpuLabel.setText(String.format("%.1f%%", cpu));
        freezeButton.setText(frozen ? "Unfreeze Tracking" : "Freeze Tracking");
        aliasField.setPromptText(alias);
        categoryChoiceBox.setValue(cat);

        List<ProcessInfo> all = new ArrayList<>(ProcessStore.getInstance().getAllRunning());
        all.sort(Comparator.comparingLong(ProcessInfo::getRamBytes).reversed());
        int ramRank = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getPid() == selectedPid) { ramRank = i + 1; break; }
        }
        all.sort(Comparator.comparingDouble(ProcessInfo::getCpuUsage).reversed());
        int cpuRank = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getPid() == selectedPid) { cpuRank = i + 1; break; }
        }
        ramRankLabel.setText(ramRank > 0 ? "No. " + ramRank + " in RAM usage" : "-");
        cpuRankLabel.setText(cpuRank > 0 ? "No. " + cpuRank + " in CPU usage" : "-");
    }

    @FXML
    public void onBackToMain() {
        selectedPid = -1;
        selectedCategory = null;
        showRightPanel(mainPanel);
        processTable.setVisible(true);
        processTable.setManaged(true);
        categoryLeftPanel.setVisible(false);
        categoryLeftPanel.setManaged(false);
    }

    @FXML public void onWorkDetailsClicked()  { showCategoryView(Category.WORK); }
    @FXML public void onFunDetailsClicked()   { showCategoryView(Category.FUN); }
    @FXML public void onOtherDetailsClicked() { showCategoryView(Category.OTHER); }

    private void showCategoryView(Category category) {
        selectedCategory = category;
        categoryTitleLabel.setText(category.toString() + " Category");
        processTable.setVisible(false);
        processTable.setManaged(false);
        categoryLeftPanel.setVisible(true);
        categoryLeftPanel.setManaged(true);
        showRightPanel(categoryRightPanel);
        updateCategoryView(category);
    }

    private void updateCategoryView(Category category) {
        List<ProcessInfo> filtered = new ArrayList<>();
        for (ProcessInfo p : ProcessStore.getInstance().getAllRunning()) {
            if (p.getCategory() == category) filtered.add(p);
        }
        categoryProcessList.setAll(filtered);

        Map<Category, Long> totals = AnalyticsService.getInstance().getCategoryTotals();
        categoryTotalTimeLabel.setText(category + " total time - " + formatTime(totals.getOrDefault(category, 0L)));

        List<Entry<String, Long>> entries = AnalyticsService.getInstance()
            .getTop10PerCategory().getOrDefault(category, List.of());
        Map<String, Long> chartData = new LinkedHashMap<>();
        for (Entry<String, Long> entry : entries) {
            if (entry.getValue() > 0) chartData.put(entry.getKey(), entry.getValue());
        }
        updatePieChart(top10PieChart, chartData);
    }

    @FXML
    public void onKillClicked() {
        if (selectedPid == -1) return;
        ProcessHandle.of(selectedPid).ifPresent(ProcessHandle::destroy);
        onBackToMain();
    }

    @FXML
    public void onFreezeClicked() {
        if (selectedPid == -1) return;
        ProcessInfo p = ProcessStore.getInstance().getByPid(selectedPid);
        if (p == null) return;
        boolean frozen;
        synchronized (p) { frozen = p.isTrackingFrozen(); }
        ProcessStore.getInstance().updateTrackingFrozen(selectedPid, !frozen);
        freezeButton.setText(!frozen ? "Unfreeze Tracking" : "Freeze Tracking");
    }

    @FXML
    public void onChangeNameClicked() {
        if (selectedPid == -1) return;
        String alias = aliasField.getText().trim();
        if (alias.isEmpty()) return;
        ProcessStore.getInstance().updateAlias(selectedPid, alias);
        aliasField.clear();
        processNameLabel.setText(alias);
        aliasField.setPromptText(alias);
        processTable.refresh();
    }

    @FXML
    public void onChangeCategoryClicked() {
        if (selectedPid == -1) return;
        Category chosen = categoryChoiceBox.getValue();
        if (chosen == null) return;
        ProcessStore.getInstance().updateCategory(selectedPid, chosen);
        processTable.refresh();
        if (categoryLeftPanel.isVisible()) categoryTable.refresh();
    }

    @FXML
    public void onSaveClicked() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Save process info");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON Files", "*.json"));
        File file = fileChooser.showSaveDialog(getStage());
        if (file == null) return;
        FileService.getInstance().saveMappingFile(file.getAbsolutePath());
    }

    @FXML
    public void onLoadClicked() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Load process info");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON Files", "*.json"));
        File file = fileChooser.showOpenDialog(getStage());
        if (file == null) return;
        new Thread(() -> {
            try {
                WatcherService.getInstance().loadChanges(Paths.get(file.getAbsolutePath()));
                Platform.runLater(() -> {
                    refreshTable();
                    refreshMainChart();
                });
            } catch (Exception e) {
                Platform.runLater(() -> showError(e));
            }
        }).start();
    }

    @FXML
    public void onShutdownClicked() {
        Platform.exit();
    }

    public void showError(Exception e) {
        new Alert(Alert.AlertType.ERROR, e.getMessage()).show();
    }


    private void showRightPanel(VBox panel) {
        for (VBox p : List.of(mainPanel, detailPanel, categoryRightPanel)) {
            p.setVisible(p == panel);
            p.setManaged(p == panel);
        }
    }

    private void updatePieChart(PieChart chart, Map<String, Long> newValues) {
        chart.getData().removeIf(d -> !newValues.containsKey(d.getName()));
        Set<String> existing = new HashSet<>();
        for (PieChart.Data d : chart.getData()) existing.add(d.getName());
        for (PieChart.Data d : chart.getData()) d.setPieValue(newValues.get(d.getName()));
        for (Entry<String, Long> entry : newValues.entrySet()) {
            if (!existing.contains(entry.getKey())) {
                chart.getData().add(new PieChart.Data(entry.getKey(), entry.getValue()));
            }
        }
    }

    private Stage getStage() {
        return (Stage) processTable.getScene().getWindow();
    }

    private double ramPercent(ProcessInfo p) {
        long total = ProcessScannerService.getInstance().getTotalMemoryBytes();
        return total > 0 ? p.getRamBytes() * 100.0 / total : 0.0;
    }

    private String formatTime(long seconds) {
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        return h + "h " + m + "m " + s + "s";
    }

    public void onPauseSnapshotsClicked(ActionEvent actionEvent) {
        pauseSnapshotsButton.setDisable(true);
        AnalyticsService.getInstance().toggleExecutor();
        if (pauseSnapshotsButton.getText().startsWith("Pause"))    {
            pauseSnapshotsButton.setText("Resume Snapshots");
        } else {
            pauseSnapshotsButton.setText("Pause Snapshots");
        }
        pauseSnapshotsButton.setDisable(false);
    }

    public void onScanIntervalChanged(MouseEvent mouseEvent) {
        AppConfig.getInstance().getMonitorInterval().set((int) (scanIntervalSlider.getValue() * 1000));
    }
}