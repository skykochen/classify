package com.example.picker.service;

import com.example.picker.entity.ImageItem;
import com.example.picker.repository.ImageItemRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriter;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.spi.ImageWriterSpi;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class ImageImportService {

    // 注册 WebP 插件
    static {
        try {
            // 使用 Class.forName 加载 WebP 插件
            Class.forName("com.luciad.imageio.webp.WebPReadParam");
            System.out.println("WebP support loaded successfully");
        } catch (ClassNotFoundException e) {
            System.err.println("WebP support not available: " + e.getMessage());
        }
    }

    private final ImageItemRepository repository;
    private final String thumbnailDir;

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp");

    public ImageImportService(ImageItemRepository repository,
                              @Value("${app.thumbnail-dir}") String thumbnailDir) {
        this.repository = repository;
        this.thumbnailDir = thumbnailDir;
    }

    public List<ImageItem> importFolder(String folderPath) throws IOException {
        Path root = Paths.get(folderPath).toAbsolutePath().normalize();
        if (!Files.exists(root) || !Files.isDirectory(root)) {
            throw new IllegalArgumentException("文件夹不存在: " + folderPath);
        }

        // 解析缩略图目录的绝对路径
        Path thumbRoot = Paths.get(thumbnailDir).toAbsolutePath().normalize();
        System.out.println("Thumbnail directory: " + thumbRoot);

        if (!Files.exists(thumbRoot)) {
            try {
                Files.createDirectories(thumbRoot);
                System.out.println("Created thumbnail directory: " + thumbRoot);
            } catch (IOException e) {
                System.err.println("Failed to create thumbnail directory: " + e.getMessage());
                throw e;
            }
        }

        List<ImageItem> result = new ArrayList<>();

        try (Stream<Path> paths = Files.walk(root)) {
            List<Path> imagePaths = paths
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return IMAGE_EXTENSIONS.stream().anyMatch(name::endsWith);
                    })
                    .toList();

            for (Path imgPath : imagePaths) {
                String absPath = imgPath.toString();
                String fileName = imgPath.getFileName().toString();

                // 基于路径 hash 生成缩略图文件名，避免重名冲突
                String hash = Integer.toHexString(absPath.hashCode());
                String thumbName = hash + "_" + fileName;
                Path thumbPath = thumbRoot.resolve(thumbName);

                if (!Files.exists(thumbPath)) {
                    try {
                        System.out.println("Generating thumbnail: " + thumbName + " for " + fileName);
                        generateThumbnail(imgPath.toFile(), thumbPath.toFile(), 300, 300);
                        System.out.println("Thumbnail generated: " + thumbPath);
                    } catch (Exception e) {
                        // 缩略图生成失败仍继续，但记录异常
                        System.err.println("Thumbnail generation failed for: " + absPath);
                        System.err.println("Error: " + e.getMessage());
                        e.printStackTrace();
                    }
                }

                // 避免重复导入同一文件
                List<ImageItem> existing = repository.findBySourceFolder(root.toString());
                boolean alreadyExists = existing.stream()
                        .anyMatch(i -> i.getOriginalPath().equals(absPath));
                if (alreadyExists) {
                    continue;
                }

                ImageItem item = new ImageItem();
                item.setSourceFolder(root.toString());
                item.setOriginalPath(absPath);
                item.setFileName(fileName);
                item.setThumbnailPath("/thumbnails/" + thumbName);
                item.setInferred(false);
                repository.save(item);
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 使用 Java 原生 ImageIO 生成缩略图
     */
    private void generateThumbnail(File sourceFile, File destFile, int maxWidth, int maxHeight) throws IOException {
        BufferedImage sourceImage = ImageIO.read(sourceFile);
        if (sourceImage == null) {
            throw new IOException("Cannot read image file: " + sourceFile.getAbsolutePath());
        }

        int sourceWidth = sourceImage.getWidth();
        int sourceHeight = sourceImage.getHeight();

        // 计算缩放比例，保持宽高比
        double scale = Math.min(
                (double) maxWidth / sourceWidth,
                (double) maxHeight / sourceHeight
        );

        // 如果图片比目标尺寸小，不放大
        if (scale >= 1.0) {
            scale = 1.0;
        }

        int newWidth = (int) (sourceWidth * scale);
        int newHeight = (int) (sourceHeight * scale);

        // 创建缩略图
        BufferedImage thumbnail = new BufferedImage(newWidth, newHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = thumbnail.createGraphics();

        // 设置高质量渲染
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // 绘制缩略图
        g.drawImage(sourceImage, 0, 0, newWidth, newHeight, null);
        g.dispose();

        // 确定输出格式
        String formatName = getFormatName(destFile.getName());

        // 保存缩略图
        boolean written = ImageIO.write(thumbnail, formatName, destFile);
        if (!written) {
            // 如果指定格式不支持，尝试用 jpg
            ImageIO.write(thumbnail, "jpg", destFile);
        }
    }

    /**
     * 根据文件名获取图片格式
     */
    private String getFormatName(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "png";
        } else if (lower.endsWith(".gif")) {
            return "gif";
        } else if (lower.endsWith(".bmp")) {
            return "bmp";
        } else {
            return "jpg";
        }
    }
}
