package com.example.picker.repository;

import com.example.picker.entity.ImageItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ImageItemRepository extends JpaRepository<ImageItem, Long> {
    List<ImageItem> findBySourceFolder(String sourceFolder);
    List<ImageItem> findByInferredFalse();
    List<ImageItem> findBySourceFolderAndInferredFalse(String sourceFolder);
}
