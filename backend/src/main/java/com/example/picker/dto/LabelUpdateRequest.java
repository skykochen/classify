package com.example.picker.dto;

public class LabelUpdateRequest {
    private Long id;
    private String manualLabel;
    private boolean organizeFiles; // 是否立即按标签整理文件

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getManualLabel() { return manualLabel; }
    public void setManualLabel(String manualLabel) { this.manualLabel = manualLabel; }

    public boolean isOrganizeFiles() { return organizeFiles; }
    public void setOrganizeFiles(boolean organizeFiles) { this.organizeFiles = organizeFiles; }
}
