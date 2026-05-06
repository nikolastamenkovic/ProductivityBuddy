package com.example.productivitybuddy.model;

import com.google.gson.annotations.SerializedName;

public enum Category {
    @SerializedName("Work") WORK,
    @SerializedName("Fun") FUN,
    @SerializedName("Other") OTHER,
    @SerializedName("Uncategorized") UNCATEGORIZED
}
