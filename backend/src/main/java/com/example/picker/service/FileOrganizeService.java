package com.example.picker.service;

import com.example.picker.entity.ImageItem;
import com.example.picker.repository.ImageItemRepository;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;

@Service
public class FileOrganizeService {

    private final ImageItemRepository repository;

    public FileOrganizeService(ImageItemRepository repository) {
        this.repository = repository;
    }

    /**
     * 根据 effectiveLabel 将 sourceFolder 下的所有图片整理到对应子文件夹中。
     * 若 effectiveLabel 为空/null，则放入 "未分类"。
     * 操作后更新数据库中的 originalPath。
     */
    public void organizeByLabels(String sourceFolder) throws IOException {
        List<ImageItem> items = repository.findBySourceFolder(sourceFolder);
        Path root = Paths.get(sourceFolder).toAbsolutePath().normalize();

        for (ImageItem item : items) {
            String label = item.getEffectiveLabel();
            if (label == null || label.isBlank()) {
                label = "未分类";
            }
            // 清理标签中的非法文件名字符
            label = sanitizeFolderName(label);

            Path currentPath = Paths.get(item.getOriginalPath()).toAbsolutePath().normalize();
            Path targetDir = root.resolve(label);
            if (!Files.exists(targetDir)) {
                Files.createDirectories(targetDir);
            }

            Path targetPath = targetDir.resolve(currentPath.getFileName());
            // 处理重名
            targetPath = resolveConflict(targetPath);

            if (!currentPath.equals(targetPath)) {
                Files.move(currentPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
                item.setOriginalPath(targetPath.toString());
                repository.save(item);
            }
        }
    }

    /**
     * 为单张图片做即时整理（修改标签后触发）
     */
    public void organizeSingleItem(ImageItem item) throws IOException {
        if (item.getSourceFolder() == null) return;

        String label = item.getEffectiveLabel();
        if (label == null || label.isBlank()) {
            label = "未分类";
        }
        label = sanitizeFolderName(label);

        Path root = Paths.get(item.getSourceFolder()).toAbsolutePath().normalize();
        Path currentPath = Paths.get(item.getOriginalPath()).toAbsolutePath().normalize();
        Path targetDir = root.resolve(label);
        if (!Files.exists(targetDir)) {
            Files.createDirectories(targetDir);
        }

        Path targetPath = targetDir.resolve(currentPath.getFileName());
        targetPath = resolveConflict(targetPath);

        if (!currentPath.equals(targetPath)) {
            Files.move(currentPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            item.setOriginalPath(targetPath.toString());
            repository.save(item);
        }
    }

    private String sanitizeFolderName(String name) {
        return name.trim()
                .replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private Path resolveConflict(Path target) {
        if (!Files.exists(target)) {
            return target;
        }
        String fileName = target.getFileName().toString();
        int dotIndex = fileName.lastIndexOf('.');
        String base = (dotIndex > 0) ? fileName.substring(0, dotIndex) : fileName;
        String ext = (dotIndex > 0) ? fileName.substring(dotIndex) : "";
        int counter = 1;
        Path resolved;
        do {
            resolved = target.getParent().resolve(base + "_" + counter + ext);
            counter++;
        } while (Files.exists(resolved));
        return resolved;
    }
}
