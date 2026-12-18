package com.expirytrack.controller;

import com.expirytrack.repo.ItemRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

// Adds the notification count to every page so the navbar bell can show it
@ControllerAdvice
public class GlobalModel {
    private final ItemRepository items;

    public GlobalModel(ItemRepository items) { this.items = items; }

    @ModelAttribute("alertCount")
    public Integer alertCount(HttpSession session) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return null;
        return (int) items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "")
                .stream().filter(i -> i.isUnreadAlert()).count();
    }
}
