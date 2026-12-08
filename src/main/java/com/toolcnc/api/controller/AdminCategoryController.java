package com.toolcnc.api.controller;

import com.toolcnc.api.dto.CategoryRequest;
import com.toolcnc.api.exception.BusinessException;
import com.toolcnc.api.exception.ErrorCode;
import com.toolcnc.api.model.Category;
import com.toolcnc.api.repository.CategoryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/categories")
@PreAuthorize("hasRole('ADMIN')")
@CrossOrigin(origins = "*")
public class AdminCategoryController {

    @Autowired
    private CategoryRepository categoryRepository;

    @PostMapping
    @CacheEvict(value = "categoryTree", allEntries = true)
    public ResponseEntity<?> createCategory(@RequestBody CategoryRequest req) {
        Category category = Category.builder()
                .name(req.getName())
                .build();
        
        if (req.getParentId() != null) {
            categoryRepository.findById(req.getParentId()).ifPresent(category::setParent);
        }
        
        Category saved = categoryRepository.save(category);
        return ResponseEntity.ok(saved);
    }

    @PutMapping("/{id}")
    @CacheEvict(value = "categoryTree", allEntries = true)
    public ResponseEntity<?> updateCategory(@PathVariable Long id, @RequestBody CategoryRequest req) {
        return categoryRepository.findById(id).map(category -> {
            category.setName(req.getName());
            
            if (req.getParentId() != null) {
                if (req.getParentId().equals(id)) {
                    throw new BusinessException(ErrorCode.BUSINESS_ERROR, "Không thể chọn chính danh mục này làm danh mục cha");
                }
                categoryRepository.findById(req.getParentId()).ifPresent(category::setParent);
            } else {
                category.setParent(null);
            }
            
            Category updated = categoryRepository.save(category);
            return ResponseEntity.ok(updated);
        }).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy danh mục"));
    }

    @DeleteMapping("/{id}")
    @CacheEvict(value = "categoryTree", allEntries = true)
    public ResponseEntity<?> deleteCategory(@PathVariable Long id) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy danh mục"));
        try {
            categoryRepository.delete(category);
            return ResponseEntity.ok(Map.of("message", "Deleted successfully"));
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.BUSINESS_ERROR, "Không thể xóa danh mục đang có sản phẩm");
        }
    }
}
