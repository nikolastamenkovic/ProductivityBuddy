package com.example.productivitybuddy.model;

import com.google.gson.annotations.SerializedName;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SavedProcessInfo {

	@SerializedName("originalName")
    private String name;
    private String aliasName;
    private Category category;
    private boolean isTrackingFreezed;
    private long totalTimeSeconds;
}