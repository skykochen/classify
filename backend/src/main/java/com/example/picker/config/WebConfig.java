package com.example.picker.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Value("${app.thumbnail-dir}")
    private String thumbnailDir;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 解析缩略图目录的绝对路径
        Path thumbPath = Paths.get(thumbnailDir).toAbsolutePath().normalize();
        String absolutePath = thumbPath.toString().replace("\\", "/");
        if (!absolutePath.endsWith("/")) {
            absolutePath += "/";
        }

        System.out.println("=== Thumbnail path configured: file:" + absolutePath + " ===");

        registry.addResourceHandler("/thumbnails/**")
                .addResourceLocations("file:" + absolutePath);
    }
}
