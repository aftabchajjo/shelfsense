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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

@Controller
public class AnalyticsController {
    private final StockEventRepository events;
    private final ItemRepository items;

    public AnalyticsController(StockEventRepository events, ItemRepository items) {
        this.events = events;
        this.items = items;
    }

    private static double money(List<StockEvent> ev, String type, ToDoubleFunction<StockEvent> f) {
        return ev.stream().filter(e -> e.getEventType().equals(type)).mapToDouble(f).sum();
    }

    private static String periodLabel(int days) {
        return days == 0 ? "All time" : days == 1 ? "Today" : days == 30 ? "Last month"
                : days == 60 ? "Last 2 months" : "Last " + days + " days";
    }

    // Top 5 products of one kind of record, biggest amount first
    private static List<Map<String, Object>> top(List<StockEvent> ev, String type, ToDoubleFunction<StockEvent> value) {
        return ev.stream().filter(e -> e.getEventType().equals(type))
                .collect(Collectors.groupingBy(e -> e.getItemName().trim().toLowerCase())).values().stream()
                .map(list -> {
                    Map<String, Object> r = new LinkedHashMap<>();
                    r.put("name", list.get(0).getItemName());
                    r.put("amount", list.stream().mapToDouble(value).sum());
                    r.put("qty", Item.num(list.stream().mapToDouble(StockEvent::getQuantity).sum())
                            + " " + Item.unitLabel(list.get(0).getUnit()));
                    return r;
                })
                .sorted((a, b) -> Double.compare((double) b.get("amount"), (double) a.get("amount")))
                .limit(5).toList();
    }

    @GetMapping("/analytics")
    public String overview(@RequestParam(defaultValue = "0") int days, HttpSession session, Model model) {
        return build("overview", days, session, model);
    }

    @GetMapping("/analytics/donated")
    public String donated(@RequestParam(defaultValue = "0") int days, HttpSession session, Model model) {
        return build("donated", days, session, model);
    }

    // Takes a record back: the units return to the shelf and the record disappears
    @PostMapping("/analytics/undo/{id}")
    public String undo(@PathVariable Long id, @RequestParam(defaultValue = "overview") String view,
                       HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        StockEvent e = events.findById(id).filter(x -> uid.equals(x.getUserId())).orElse(null);
        String back = view.equals("donated") ? "redirect:/analytics/donated" : "redirect:/analytics";
        if (e == null) return back;

        Item item = e.getItemId() == null ? null : items.findByIdAndUserId(e.getItemId(), uid).orElse(null);
        if (item != null) {
            item.setQuantity(item.getQuantity() + e.getQuantity());
            item.setStatus("active");
            item.setClosedAt(null);
            items.save(item);
        }
        events.delete(e);
        ra.addFlashAttribute("success", item != null
                ? "Record undone. " + e.getQuantityText() + " is back in your stock."
                : "Record removed. The item no longer exists, so no stock was changed.");
        return back;
    }

    private String build(String view, int days, HttpSession session, Model model) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";

        // Records in the chosen period (1 day = today only)
        LocalDate from = days > 0 ? LocalDate.now().minusDays(days - 1L) : null;
        List<StockEvent> ev = events.findByUserIdOrderByEventDateDescIdDesc(uid).stream()
                .filter(e -> from == null || !e.getEventDate().isBefore(from)).toList();
        double revenue = money(ev, "SOLD", StockEvent::getRevenue);
        double soldCost = money(ev, "SOLD", StockEvent::getCostValue);

        // Stock that needs action right now (expired or expiring within 3 days), oldest first
        List<Item> active = items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "");
        List<Item> atRisk = active.stream().filter(i -> !i.getState().equals("fresh")).toList();

        model.addAttribute("view", view);
        model.addAttribute("days", days);
        model.addAttribute("period", periodLabel(days));
        model.addAttribute("path", view.equals("donated") ? "/analytics/donated" : "/analytics");
        model.addAttribute("revenue", revenue);
        model.addAttribute("marginEarned", revenue - soldCost);
        model.addAttribute("lossValue", money(ev, "WASTED", StockEvent::getCostValue));
        model.addAttribute("donatedValue", money(ev, "DONATED", StockEvent::getCostValue));
        model.addAttribute("donatedCount", ev.stream().filter(e -> e.getEventType().equals("DONATED")).count());
        model.addAttribute("atRisk", atRisk);
        model.addAttribute("riskGain", atRisk.stream().mapToDouble(Item::getMarginValue).sum());
        model.addAttribute("riskLoss", atRisk.stream().mapToDouble(Item::getValue).sum());
        model.addAttribute("labels", Batches.labels(active));
        model.addAttribute("bestMargin", top(ev, "SOLD", StockEvent::getMargin));
        model.addAttribute("mostWasted", top(ev, "WASTED", StockEvent::getCostValue));
        model.addAttribute("rows", ev.stream()
                .filter(e -> view.equals("overview") || e.getEventType().equals("DONATED"))
                .limit(20).toList());
        return "analytics";
    }
}
