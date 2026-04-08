package com.example.picker.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "image_item")
public class ImageItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String sourceFolder;   // 用户导入时的根文件夹
    private String originalPath;   // 原始文件绝对路径
    private String fileName;
    private String thumbnailPath;  // 缩略图相对/绝对路径

    private String predictedLabel; // 模型预测标签
    private Double confidence;     // 置信度

    private String manualLabel;    // 用户手动修正标签（以这个为最终整理依据）
    private Boolean inferred = false;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getSourceFolder() { return sourceFolder; }
    public void setSourceFolder(String sourceFolder) { this.sourceFolder = sourceFolder; }

    public String getOriginalPath() { return originalPath; }
    public void setOriginalPath(String originalPath) { this.originalPath = originalPath; }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getThumbnailPath() { return thumbnailPath; }
    public void setThumbnailPath(String thumbnailPath) { this.thumbnailPath = thumbnailPath; }

    public String getPredictedLabel() { return predictedLabel; }
    public void setPredictedLabel(String predictedLabel) { this.predictedLabel = predictedLabel; }

    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }

    public String getManualLabel() { return manualLabel; }
    public void setManualLabel(String manualLabel) { this.manualLabel = manualLabel; }

    public Boolean getInferred() { return inferred; }
    public void setInferred(Boolean inferred) { this.inferred = inferred; }

    /**
     * 获取最终用于整理文件夹的标签：手动标签优先，其次预测标签
     */
    @Transient
    public String getEffectiveLabel() {
        if (manualLabel != null && !manualLabel.isBlank()) {
            return manualLabel;
        }
        return predictedLabel;
    }
}
