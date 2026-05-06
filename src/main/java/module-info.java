module com.example.productivitybuddy {
    requires javafx.controls;
    requires javafx.fxml;
    requires static lombok;
    requires com.google.gson;
    requires com.github.oshi;

    opens com.example.productivitybuddy to javafx.fxml;
    opens com.example.productivitybuddy.controller to javafx.fxml;
    opens com.example.productivitybuddy.model to com.google.gson;
    exports com.example.productivitybuddy;
}