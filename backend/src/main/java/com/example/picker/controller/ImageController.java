package com.example.picker.controller;

import com.example.picker.dto.ImportRequest;
import com.example.picker.dto.LabelUpdateRequest;
import com.example.picker.entity.ImageItem;
import com.example.picker.repository.ImageItemRepository;
import com.example.picker.service.FileOrganizeService;
import com.example.picker.service.ImageImportService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@RestController
@RequestMapping("/api/images")
public class ImageController {

    private final ImageImportService importService;
    private final ImageItemRepository repository;
    private final FileOrganizeService organizeService;

    public ImageController(ImageImportService importService,
                           ImageItemRepository repository,
                           FileOrganizeService organizeService) {
        this.importService = importService;
        this.repository = repository;
        this.organizeService = organizeService;
    }

    private static Map<String, Object> result(boolean success, String message) {
        Map<String, Object> map = new HashMap<>();
        map.put("success", success);
        map.put("message", message != null ? message : "");
        return map;
    }

    @PostMapping("/import")
    public ResponseEntity<?> importFolder(@RequestBody ImportRequest request) {
        try {
            List<ImageItem> imported = importService.importFolder(request.getFolderPath());
            Map<String, Object> res = new HashMap<>();
            res.put("success", true);
            res.put("count", imported.size());
            res.put("folder", request.getFolderPath());
            return ResponseEntity.ok(res);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(result(false, e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<List<ImageItem>> listAll() {
        return ResponseEntity.ok(repository.findAll());
    }

    private static String normalizePath(String p) {
        if (p == null) return null;
        Path path = Paths.get(p).toAbsolutePath().normalize();
        return path.toString();
    }

    @GetMapping("/folder")
    public ResponseEntity<List<ImageItem>> listByFolder(@RequestParam String path) {
        return ResponseEntity.ok(repository.findBySourceFolder(normalizePath(path)));
    }

    @PostMapping("/label")
    public ResponseEntity<?> updateLabel(@RequestBody LabelUpdateRequest request) {
        ImageItem item = repository.findById(request.getId()).orElse(null);
        if (item == null) {
            return ResponseEntity.badRequest().body(result(false, "记录不存在"));
        }
        item.setManualLabel(request.getManualLabel());
        repository.save(item);

        if (request.isOrganizeFiles()) {
            try {
                organizeService.organizeSingleItem(item);
            } catch (IOException e) {
                return ResponseEntity.badRequest().body(result(false, "标签保存成功，但文件整理失败: " + e.getMessage()));
            }
        }
        return ResponseEntity.ok(result(true, null));
    }

    @PostMapping("/organize")
    public ResponseEntity<?> organizeFolder(@RequestBody ImportRequest request) {
        try {
            organizeService.organizeByLabels(normalizePath(request.getFolderPath()));
            return ResponseEntity.ok(result(true, null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(result(false, e.getMessage()));
        }
    }

    /**
     * 浏览文件夹内容
     */
    @GetMapping("/browse")
    public ResponseEntity<?> browseFolder(@RequestParam(required = false, defaultValue = "") String path) {
        try {
            String targetPath = path.isEmpty() ? System.getProperty("user.home") : path;
            Path folder = Paths.get(targetPath).toAbsolutePath().normalize();

            if (!Files.exists(folder) || !Files.isDirectory(folder)) {
                return ResponseEntity.badRequest().body(result(false, "文件夹不存在: " + targetPath));
            }

            List<Map<String, Object>> items = new ArrayList<>();

            try (Stream<Path> paths = Files.list(folder)) {
                items = paths.map(p -> {
                    Map<String, Object> item = new HashMap<>();
                    item.put("name", p.getFileName().toString());
                    item.put("path", p.toString());
                    item.put("isDirectory", Files.isDirectory(p));
                    try {
                        item.put("size", Files.size(p));
                    } catch (IOException e) {
                        item.put("size", 0L);
                    }
                    return item;
                }).collect(Collectors.toList());
            }

            Map<String, Object> result = new HashMap<>();
            result.put("currentPath", folder.toString());
            result.put("parentPath", folder.getParent() != null ? folder.getParent().toString() : null);
            result.put("items", items);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(result(false, e.getMessage()));
        }
    }

    /**
     * 获取可用磁盘列表（Windows）
     */
    @GetMapping("/drives")
    public ResponseEntity<?> getDrives() {
        List<Map<String, Object>> drives = new ArrayList<>();
        File[] roots = File.listRoots();
        for (File root : roots) {
            Map<String, Object> drive = new HashMap<>();
            drive.put("path", root.getAbsolutePath());
            drive.put("name", root.toString());
            drives.add(drive);
        }
        return ResponseEntity.ok(drives);
    }
}
