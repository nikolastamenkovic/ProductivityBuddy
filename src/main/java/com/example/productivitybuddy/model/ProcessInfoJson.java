package com.example.productivitybuddy.model;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class ProcessInfoJson {
    private List<SavedProcessInfo> processes;
}