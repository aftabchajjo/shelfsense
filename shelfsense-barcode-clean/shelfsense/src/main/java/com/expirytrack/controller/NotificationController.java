package com.expirytrack.controller;

import com.expirytrack.model.Item;
import com.expirytrack.repo.ItemRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
public class NotificationController {
    private final ItemRepository items;

    public NotificationController(ItemRepository items) { this.items = items; }

    @GetMapping("/notifications")
    public String page(HttpSession session, Model model) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        String shop = String.valueOf(session.getAttribute("shopName"));

        // Already sorted by expiry date, so the oldest (expired) items come first
        List<Item> alerts = items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "")
                .stream().filter(i -> !i.getState().equals("fresh")).toList();

        // Alerts that have not been reviewed yet. Opening this page does not change anything.
        Set<Long> newIds = alerts.stream().filter(Item::isUnreadAlert).map(Item::getId).collect(Collectors.toSet());

        // A WhatsApp link that opens with the expiry list already typed
        if (!alerts.isEmpty()) {
            StringBuilder sb = new StringBuilder("*" + shop + "* - expiry list\n");
            for (Item i : alerts) {
                sb.append("• ").append(i.getName()).append(" (").append(i.getQuantityText())
                  .append("): ").append(i.getDueText()).append("\n");
            }
            model.addAttribute("waAlerts", "https://wa.me/?text="
                    + URLEncoder.encode(sb.toString(), StandardCharsets.UTF_8).replace("+", "%20"));
        }

        model.addAttribute("alerts", alerts);
        model.addAttribute("newIds", newIds);
        return "notifications";
    }

    // Only the alert you click Review on is marked as read. Then you are taken to that product.
    @PostMapping("/notifications/review/{id}")
    public String review(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        items.findByIdAndUserId(id, uid).ifPresent(item -> {
            item.setSeenState(item.getState());
            items.save(item);
            ra.addAttribute("q", item.getName());
        });
        return "redirect:/dashboard";
    }
}
