package com.example.picker.controller;

import com.example.picker.dto.InferenceRequest;
import com.example.picker.entity.ImageItem;
import com.example.picker.repository.ImageItemRepository;
import com.example.picker.service.FileOrganizeService;
import com.example.picker.service.PythonInferenceService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/inference")
public class InferenceController {

    private final PythonInferenceService inferenceService;
    private final ImageItemRepository repository;
    private final FileOrganizeService organizeService;

    public InferenceController(PythonInferenceService inferenceService,
                               ImageItemRepository repository,
                               FileOrganizeService organizeService) {
        this.inferenceService = inferenceService;
        this.repository = repository;
        this.organizeService = organizeService;
    }

    private static Map<String, Object> result(boolean success, String message) {
        Map<String, Object> map = new HashMap<>();
        map.put("success", success);
        map.put("message", message != null ? message : "");
        return map;
    }

    @GetMapping("/classes")
    public ResponseEntity<?> getClasses(@RequestParam String modelPath) {
        try {
            List<String> classes = inferenceService.getClasses(modelPath);
            Map<String, Object> res = new HashMap<>();
            res.put("success", true);
            res.put("classes", classes);
            return ResponseEntity.ok(res);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(result(false, e.getMessage()));
        }
    }

    @PostMapping("/run")
    public ResponseEntity<?> runInference(@RequestBody InferenceRequest request) {
        try {
            List<ImageItem> pending = repository.findByInferredFalse();
            if (pending.isEmpty()) {
                Map<String, Object> res = new HashMap<>();
                res.put("success", true);
                res.put("message", "没有待推理的图片");
                res.put("count", 0);
                res.put("skipped", List.of());
                return ResponseEntity.ok(res);
            }
            PythonInferenceService.InferenceResult result = inferenceService.runInference(
                    request.getModelPath(), pending, organizeService);
            Map<String, Object> res = new HashMap<>();
            res.put("success", true);
            res.put("message", "推理完成");
            res.put("count", result.getProcessedCount());
            res.put("skipped", result.getSkippedFiles());
            return ResponseEntity.ok(res);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(result(false, e.getMessage()));
        }
    }

    private static String normalizePath(String p) {
        if (p == null) return null;
        Path path = Paths.get(p).toAbsolutePath().normalize();
        return path.toString();
    }

    @PostMapping("/run-folder")
    public ResponseEntity<?> runInferenceForFolder(@RequestParam String folderPath,
                                                   @RequestBody InferenceRequest request) {
        try {
            folderPath = normalizePath(folderPath);
            List<ImageItem> pending = repository.findBySourceFolderAndInferredFalse(folderPath);
            if (pending.isEmpty()) {
                Map<String, Object> res = new HashMap<>();
                res.put("success", true);
                res.put("message", "该文件夹下没有待推理的图片");
                res.put("count", 0);
                res.put("skipped", List.of());
                return ResponseEntity.ok(res);
            }
            PythonInferenceService.InferenceResult result = inferenceService.runInference(
                    request.getModelPath(), pending, organizeService);
            Map<String, Object> res = new HashMap<>();
            res.put("success", true);
            res.put("message", "推理完成");
            res.put("count", result.getProcessedCount());
            res.put("skipped", result.getSkippedFiles());
            return ResponseEntity.ok(res);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(result(false, e.getMessage()));
        }
    }
}
