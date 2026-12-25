package com.expirytrack.controller;

import com.expirytrack.model.Item;
import com.expirytrack.model.User;
import com.expirytrack.repo.ItemRepository;
import com.expirytrack.repo.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

// Adds the notification count and alert window to every page
@ControllerAdvice
public class GlobalModel {
    private final ItemRepository items;
    private final UserRepository users;

    public GlobalModel(ItemRepository items, UserRepository users) {
        this.items = items;
        this.users = users;
    }

    @ModelAttribute("alertDays")
    public int alertDays(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) return 3;
        Object cached = session.getAttribute("alertDays");
        if (cached instanceof Integer d && d > 0) return d;
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return 3;
        int d = users.findById(uid).map(User::getAlertDays).orElse(3);
        session.setAttribute("alertDays", d);
        return d;
    }

    @ModelAttribute("alertCount")
    public Integer alertCount(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) return null;
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return null;
        int days = alertDays(req);
        List<Item> active = items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "");
        Item.applyAlertDays(active, days);
        return (int) active.stream().filter(Item::isUnreadAlert).count();
    }

    @ModelAttribute("themeColor")
    public String themeColor(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) return "emerald";
        Object cached = session.getAttribute("themeColor");
        if (cached instanceof String c && !c.isBlank()) return c;
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "emerald";
        String c = users.findById(uid).map(User::getThemeColor).orElse("emerald");
        session.setAttribute("themeColor", c);
        return c;
    }
}
