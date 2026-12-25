package com.expirytrack.controller;

import com.expirytrack.model.Item;
import com.expirytrack.model.StockEvent;
import com.expirytrack.repo.ItemRepository;
import com.expirytrack.repo.StockEventRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.Map;

@Controller
public class StockController {
    private static final Map<String, String> HEADINGS = Map.of(
            "SOLD", "Record a sale",
            "WASTED", "Record wasted or damaged items",
            "DONATED", "Record donated or used items");
    private final ItemRepository items;
    private final StockEventRepository events;

    public StockController(ItemRepository items, StockEventRepository events) {
        this.items = items;
        this.events = events;
    }

    // The page that asks "how many?" (or "how much?" for kg and litres)
    @GetMapping("/record/{id}")
    public String form(@PathVariable Long id, @RequestParam String type, HttpSession session, Model model) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        Item item = items.findByIdAndUserId(id, uid).orElse(null);
        if (item == null || !HEADINGS.containsKey(type)) return "redirect:/dashboard";
        model.addAttribute("item", item);
        model.addAttribute("type", type);
        model.addAttribute("heading", HEADINGS.get(type));
        model.addAttribute("price", item.getMrp());
        return "record";
    }

    @PostMapping("/record/{id}")
    public String save(@PathVariable Long id, @RequestParam String type, @RequestParam double quantity,
                       @RequestParam(required = false) Double price,
                       @RequestParam(defaultValue = "") String q,
                       @RequestParam(defaultValue = "") String category,
                       @RequestParam(defaultValue = "all") String filter,
                       @RequestParam(defaultValue = "expiry") String sort,
                       HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        Item item = items.findByIdAndUserId(id, uid).orElse(null);
        if (item == null || !HEADINGS.containsKey(type)) return "redirect:/dashboard";

        quantity = Math.round(quantity * 100) / 100.0;
        double have = item.getQuantity() == null ? 0 : item.getQuantity();
        boolean wholeOk = !"pcs".equals(item.getUnit()) || quantity == Math.rint(quantity);
        if (quantity <= 0 || quantity > have + 0.0001 || !wholeOk) {
            ra.addFlashAttribute("error", "Please enter a valid quantity. You have " + item.getQuantityText() + ".");
            return backToDash(ra, q, category, filter, sort);
        }

        double cost = item.getCost() == null ? 0 : item.getCost();
        double unitPrice = type.equals("SOLD") && price != null && price >= 0 ? price : 0;
        StockEvent e = new StockEvent(uid, item.getId(), item.getName(), item.getCategory(), type,
                quantity, item.getUnit(), unitPrice * quantity, cost * quantity);
        events.save(e);

        double left = Math.round((have - quantity) * 100) / 100.0;   // the rest stays on the shelf
        item.setQuantity(Math.max(left, 0));
        if (left <= 0.0001) {
            item.setStatus("closed");
            item.setClosedAt(LocalDate.now());
        }
        items.save(item);

        String amount = e.getQuantityText();
        String text = switch (type) {
            case "SOLD" -> String.format("Sold %s of %s. Revenue ₹%.2f, margin ₹%.2f.",
                    amount, item.getName(), e.getRevenue(), e.getMargin());
            case "WASTED" -> String.format("%s of %s recorded as wasted. Loss ₹%.2f.",
                    amount, item.getName(), e.getCostValue());
            default -> String.format("%s of %s recorded as donated / used (₹%.2f at cost).",
                    amount, item.getName(), e.getCostValue());
        };
        ra.addFlashAttribute("success", text);
        return backToDash(ra, q, category, filter, sort);
    }

    private String backToDash(RedirectAttributes ra, String q, String category, String filter, String sort) {
        if (!q.isEmpty()) ra.addAttribute("q", q);
        if (!category.isEmpty()) ra.addAttribute("category", category);
        if (!"all".equals(filter)) ra.addAttribute("filter", filter);
        if (!"expiry".equals(sort)) ra.addAttribute("sort", sort);
        return "redirect:/dashboard";
    }
}
