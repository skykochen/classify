package com.example.picker.service;

import com.example.picker.entity.ImageItem;
import com.example.picker.repository.ImageItemRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class PythonInferenceService {

    private final ImageItemRepository repository;
    private final String pythonScriptPath;
    private final String pythonCmd;
    private final ObjectMapper mapper = new ObjectMapper();

    public PythonInferenceService(ImageItemRepository repository,
                                  @Value("${app.python-script}") String pythonScriptPath,
                                  @Value("${app.python-cmd}") String pythonCmd) {
        this.repository = repository;
        this.pythonScriptPath = pythonScriptPath;
        this.pythonCmd = pythonCmd;
    }

    private List<String> buildCommand(String... args) {
        List<String> cmd = new ArrayList<>();
        if (pythonCmd != null && !pythonCmd.isBlank()) {
            for (String part : pythonCmd.split("\\s+")) {
                if (!part.isEmpty()) {
                    cmd.add(part);
                }
            }
        } else {
            cmd.add("python");
        }
        cmd.add(pythonScriptPath);
        Collections.addAll(cmd, args);
        return cmd;
    }

    public List<String> getClasses(String modelPath) {
        try {
            Path temp = Files.createTempFile("inference_empty", ".json");
            mapper.writeValue(temp.toFile(), Collections.emptyList());

            List<String> cmd = buildCommand("--input", temp.toString(), "--model", modelPath);
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.environment().put("PYTHONIOENCODING", "utf-8");
            pb.redirectErrorStream(true);
            Process process = pb.start();

            StringBuilder out = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    out.append(line);
                }
            }
            process.waitFor();
            Files.deleteIfExists(temp);

            JsonNode root = mapper.readTree(out.toString());

            // 检查是否有错误
            JsonNode errorNode = root.get("error");
            if (errorNode != null) {
                throw new RuntimeException(errorNode.asText());
            }

            JsonNode classesNode = root.get("classes");
            List<String> classes = new ArrayList<>();
            if (classesNode != null && classesNode.isObject()) {
                classesNode.fields().forEachRemaining(entry -> classes.add(entry.getValue().asText()));
            }
            return classes;
        } catch (Exception e) {
            throw new RuntimeException("获取模型类别失败: " + e.getMessage(), e);
        }
    }

    public InferenceResult runInference(String modelPath, List<ImageItem> items, FileOrganizeService organizeService) {
        if (items == null || items.isEmpty()) {
            return new InferenceResult(0, Collections.emptyList());
        }
        try {
            return runBatch(modelPath, items, organizeService);
        } catch (Exception e) {
            throw new RuntimeException("推理失败: " + e.getMessage(), e);
        }
    }

    // 推理结果类
    public static class InferenceResult {
        private final int processedCount;
        private final List<SkippedFile> skippedFiles;

        public InferenceResult(int processedCount, List<SkippedFile> skippedFiles) {
            this.processedCount = processedCount;
            this.skippedFiles = skippedFiles;
        }

        public int getProcessedCount() { return processedCount; }
        public List<SkippedFile> getSkippedFiles() { return skippedFiles; }
    }

    public static class SkippedFile {
        private final String path;
        private final String reason;

        public SkippedFile(String path, String reason) {
            this.path = path;
            this.reason = reason;
        }

        public String getPath() { return path; }
        public String getReason() { return reason; }
    }

    private InferenceResult runBatch(String modelPath, List<ImageItem> batch, FileOrganizeService organizeService) throws Exception {
        List<String> paths = batch.stream().map(ImageItem::getOriginalPath).toList();
        Path temp = Files.createTempFile("inference_batch", ".json");
        mapper.writeValue(temp.toFile(), paths);

        List<String> cmd = buildCommand("--input", temp.toString(), "--model", modelPath);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        pb.redirectErrorStream(true);
        Process process = pb.start();

        StringBuilder out = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line);
            }
        }
        int exit = process.waitFor();
        Files.deleteIfExists(temp);

        if (exit != 0) {
            throw new RuntimeException("Python 推理脚本返回非零退出码: " + out);
        }

        JsonNode root = mapper.readTree(out.toString());

        // 检查是否有错误
        JsonNode errorNode = root.get("error");
        if (errorNode != null) {
            throw new RuntimeException(errorNode.asText());
        }

        JsonNode results = root.get("results");
        if (results == null || !results.isArray()) {
            throw new RuntimeException("推理返回格式异常，缺少 results 数组");
        }

        // 收集跳过的文件
        List<SkippedFile> skippedFiles = new ArrayList<>();
        JsonNode skippedNode = root.get("skipped");
        if (skippedNode != null && skippedNode.isArray()) {
            for (JsonNode skip : skippedNode) {
                String path = skip.get("path").asText();
                String reason = skip.get("reason").asText();
                skippedFiles.add(new SkippedFile(path, reason));
                System.err.println("[跳过] " + path + " - " + reason);
            }
            System.out.println("推理完成，跳过 " + skippedNode.size() + " 个无效文件");
        }

        int processedCount = 0;
        for (JsonNode node : results) {
            String path = node.get("path").asText();
            String className = node.get("class_name").asText();
            double confidence = node.get("confidence").asDouble();

            // 规范化路径进行比较（处理反斜杠和正斜杠不一致问题）
            String normalizedPath = path.replace("\\", "/");

            ImageItem item = batch.stream()
                    .filter(img -> {
                        String imgPath = img.getOriginalPath();
                        return imgPath != null && imgPath.replace("\\", "/").equals(normalizedPath);
                    })
                    .findFirst()
                    .orElse(null);

            if (item != null) {
                item.setPredictedLabel(className);
                item.setConfidence(confidence);
                item.setInferred(true);
                repository.save(item);
                processedCount++;
                // 只有没有手动标签时才自动整理
                if (item.getManualLabel() == null || item.getManualLabel().isBlank()) {
                    organizeService.organizeSingleItem(item);
                }
            } else {
                System.err.println("Warning: Could not find matching item for path: " + path);
            }
        }

        return new InferenceResult(processedCount, skippedFiles);
    }
}
