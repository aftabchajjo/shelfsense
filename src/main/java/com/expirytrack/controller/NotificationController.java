package com.expirytrack.controller;

import com.expirytrack.model.Item;
import com.expirytrack.model.User;
import com.expirytrack.repo.ItemRepository;
import com.expirytrack.repo.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
public class NotificationController {
    private final ItemRepository items;
    private final UserRepository users;

    public NotificationController(ItemRepository items, UserRepository users) {
        this.items = items;
        this.users = users;
    }

    private int alertDays(HttpSession s, Long uid) {
        Object cached = s.getAttribute("alertDays");
        if (cached instanceof Integer d && d > 0) return d;
        return users.findById(uid).map(User::getAlertDays).orElse(3);
    }

    @GetMapping("/notifications")
    public String page(@RequestParam(defaultValue = "all") String tab, HttpSession session, Model model) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        String shop = String.valueOf(session.getAttribute("shopName"));
        int days = alertDays(session, uid);

        // Already sorted by expiry date, so the oldest (expired) items come first
        List<Item> active = items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "");
        Item.applyAlertDays(active, days);
        List<Item> allAlerts = active.stream().filter(i -> !i.getState().equals("fresh")).toList();

        // Alerts that have not been reviewed yet. Opening this page does not change anything.
        Set<Long> newIds = allAlerts.stream().filter(Item::isUnreadAlert).map(Item::getId).collect(Collectors.toSet());
        long expiredCount = allAlerts.stream().filter(i -> "expired".equals(i.getState())).count();
        long soonCount = allAlerts.stream().filter(i -> "soon".equals(i.getState())).count();
        double riskValue = allAlerts.stream().mapToDouble(Item::getMrpValue).sum();

        List<Item> alerts = switch (tab) {
            case "expired" -> allAlerts.stream().filter(i -> "expired".equals(i.getState())).toList();
            case "soon" -> allAlerts.stream().filter(i -> "soon".equals(i.getState())).toList();
            case "unread" -> allAlerts.stream().filter(Item::isUnreadAlert).toList();
            default -> allAlerts;
        };

        // A WhatsApp link that opens with the expiry list already typed
        if (!allAlerts.isEmpty()) {
            StringBuilder sb = new StringBuilder("*" + shop + "* - expiry list\n");
            for (Item i : allAlerts) {
                sb.append("• ").append(i.getName()).append(" (").append(i.getQuantityText())
                  .append("): ").append(i.getDueText()).append("\n");
            }
            model.addAttribute("waAlerts", "https://wa.me/?text="
                    + URLEncoder.encode(sb.toString(), StandardCharsets.UTF_8).replace("+", "%20"));
        }

        model.addAttribute("alerts", alerts);
        model.addAttribute("allCount", allAlerts.size());
        model.addAttribute("expiredCount", expiredCount);
        model.addAttribute("soonCount", soonCount);
        model.addAttribute("unreadCount", newIds.size());
        model.addAttribute("riskValue", riskValue);
        model.addAttribute("newIds", newIds);
        model.addAttribute("tab", tab);
        return "notifications";
    }

    @GetMapping("/notifications/export")
    public ResponseEntity<byte[]> exportCsv(HttpSession session) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return ResponseEntity.status(401).build();
        int days = alertDays(session, uid);

        List<Item> active = items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "");
        Item.applyAlertDays(active, days);
        List<Item> alerts = active.stream().filter(i -> !i.getState().equals("fresh")).toList();

        StringBuilder csv = new StringBuilder();
        csv.append("Product,Category,Location,Barcode,Quantity,Unit,Expiry Date,Status,Purchase Value (INR),MRP Value (INR)\n");
        for (Item i : alerts) {
            csv.append(csvCell(i.getName())).append(',')
               .append(csvCell(i.getCategory())).append(',')
               .append(csvCell(i.getLocation())).append(',')
               .append(csvCell(i.getBarcode())).append(',')
               .append(Item.num(i.getQuantity() == null ? 0 : i.getQuantity())).append(',')
               .append(csvCell(i.getUnitLabel())).append(',')
               .append(i.getExpiryDate()).append(',')
               .append(csvCell(i.getDueText())).append(',')
               .append(String.format(Locale.ENGLISH, "%.2f", i.getValue())).append(',')
               .append(String.format(Locale.ENGLISH, "%.2f", i.getMrpValue())).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"shelfsense-expiring.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String csvCell(String v) {
        if (v == null) return "";
        String s = v.replace("\r", " ").replace("\n", " ");
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    // Only the alert you click Review on is marked as read. Then you are taken to that product.
    @PostMapping("/notifications/review/{id}")
    public String review(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        int days = alertDays(session, uid);
        items.findByIdAndUserId(id, uid).ifPresent(item -> {
            item.setAlertDays(days);
            item.setSeenState(item.getState());
            items.save(item);
            ra.addAttribute("q", item.getName());
        });
        return "redirect:/dashboard";
    }

    // Marks every unread alert as read so all "New" badges and the navbar count clear immediately
    @PostMapping("/notifications/review-all")
    public String reviewAll(HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        int days = alertDays(session, uid);
        List<Item> active = items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "");
        Item.applyAlertDays(active, days);
        List<Item> changed = new java.util.ArrayList<>();
        for (Item item : active) {
            if (item.isUnreadAlert()) {
                item.setSeenState(item.getState());
                changed.add(item);
            }
        }
        if (!changed.isEmpty()) {
            items.saveAll(changed);
            ra.addFlashAttribute("success", "Marked " + changed.size() + " alert(s) as read.");
        } else {
            ra.addFlashAttribute("success", "All alerts are already read.");
        }
        return "redirect:/notifications";
    }
}
