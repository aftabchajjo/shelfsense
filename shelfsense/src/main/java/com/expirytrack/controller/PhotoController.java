package com.expirytrack.controller;

import com.expirytrack.repo.ItemPhotoRepository;
import com.expirytrack.repo.ItemRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.time.Duration;

// Sends a product picture to the browser. Only the shop that owns the item can see it.
@Controller
public class PhotoController {
    private final ItemRepository items;
    private final ItemPhotoRepository photos;

    public PhotoController(ItemRepository items, ItemPhotoRepository photos) {
        this.items = items;
        this.photos = photos;
    }

    @GetMapping("/photo/{id}")
    public ResponseEntity<byte[]> photo(@PathVariable Long id, HttpSession session) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null || items.findByIdAndUserId(id, uid).isEmpty()) return ResponseEntity.notFound().build();
        return photos.findById(id)
                .map(p -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(p.getContentType()))
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate())
                        .body(p.getData()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
