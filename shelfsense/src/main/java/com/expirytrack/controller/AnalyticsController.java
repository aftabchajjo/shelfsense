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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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

    private static double units(List<StockEvent> ev, String type) {
        return ev.stream().filter(e -> e.getEventType().equals(type)).mapToDouble(StockEvent::getQuantity).sum();
    }
    private static double money(List<StockEvent> ev, String type, ToDoubleFunction<StockEvent> f) {
        return ev.stream().filter(e -> e.getEventType().equals(type)).mapToDouble(f).sum();
    }
    private static long pct(double part, double total) { return total == 0 ? 0 : Math.round(100.0 * part / total); }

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
                ? "Record undone. " + e.getQuantity() + " unit(s) are back in your stock."
                : "Record removed. The item no longer exists, so no stock was changed.");
        return back;
    }

    private String build(String view, int days, HttpSession session, Model model) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";

        // ----- sales, losses and donations in the chosen period (1 day = today only) -----
        LocalDate from = days > 0 ? LocalDate.now().minusDays(days - 1L) : null;   // 0 = all time
        List<StockEvent> ev = events.findByUserIdOrderByEventDateDescIdDesc(uid).stream()
                .filter(e -> from == null || !e.getEventDate().isBefore(from)).toList();
        double sold = units(ev, "SOLD"), wasted = units(ev, "WASTED"), donated = units(ev, "DONATED");
        double total = sold + wasted + donated;
        double revenue = money(ev, "SOLD", StockEvent::getRevenue);
        double soldCost = money(ev, "SOLD", StockEvent::getCostValue);

        // ----- stock on the shelves right now -----
        List<Item> active = items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "");
        List<Item> soon = active.stream().filter(i -> i.getState().equals("soon")).toList();
        List<Item> expired = active.stream().filter(i -> i.getState().equals("expired")).toList();

        // Table: category > product > units in b1, b2, b3 ...
        var grouped = active.stream().collect(Collectors.groupingBy(
                i -> i.getCategory() == null ? "Other" : i.getCategory(), TreeMap::new,
                Collectors.groupingBy(Batches::key, TreeMap::new, Collectors.toList())));
        List<Map<String, Object>> matrix = new ArrayList<>();
        int[] mostBatches = {1};
        grouped.forEach((category, byProduct) -> byProduct.forEach((key, group) -> {
            List<Item> batches = group.stream()
                    .sorted(Comparator.comparing(Item::getExpiryDate).thenComparing(Item::getId)).toList();
            mostBatches[0] = Math.max(mostBatches[0], batches.size());
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("category", category);
            r.put("name", batches.get(0).getName());
            r.put("unit", batches.get(0).getUnitLabel());
            r.put("units", batches.stream().map(b -> Item.num(b.getQuantity())).toList());
            r.put("total", Item.num(batches.stream().mapToDouble(Item::getQuantity).sum()));
            matrix.add(r);
        }));
        List<String> batchHeaders = new ArrayList<>();
        for (int n = 1; n <= mostBatches[0]; n++) batchHeaders.add("b" + n);

        // Table: every batch with its margin, gain if sold and loss if not sold
        List<Item> detail = active.stream().sorted(
                Comparator.comparing((Item i) -> i.getCategory() == null ? "" : i.getCategory())
                        .thenComparing(i -> i.getName().toLowerCase())
                        .thenComparing(Item::getExpiryDate)
                        .thenComparing(Item::getId)).toList();

        model.addAttribute("view", view);
        model.addAttribute("days", days);
        model.addAttribute("path", view.equals("donated") ? "/analytics/donated" : "/analytics");
        model.addAttribute("total", total);
        model.addAttribute("sold", sold);
        model.addAttribute("wasted", wasted);
        model.addAttribute("donated", donated);
        model.addAttribute("pctSold", pct(sold, total));
        model.addAttribute("pctWasted", pct(wasted, total));
        model.addAttribute("pctDonated", pct(donated, total));
        model.addAttribute("revenue", revenue);
        model.addAttribute("marginEarned", revenue - soldCost);
        model.addAttribute("lossValue", money(ev, "WASTED", StockEvent::getCostValue));
        model.addAttribute("donatedValue", money(ev, "DONATED", StockEvent::getCostValue));
        model.addAttribute("stockValue", active.stream().mapToDouble(Item::getValue).sum());
        model.addAttribute("marginAll", active.stream().mapToDouble(Item::getMarginValue).sum());
        model.addAttribute("marginSoon", soon.stream().mapToDouble(Item::getMarginValue).sum());
        model.addAttribute("valueSoon", soon.stream().mapToDouble(Item::getValue).sum());
        model.addAttribute("expiredCount", expired.size());
        model.addAttribute("expiredValue", expired.stream().mapToDouble(Item::getValue).sum());
        model.addAttribute("matrix", matrix);
        model.addAttribute("batchHeaders", batchHeaders);
        model.addAttribute("detail", detail);
        model.addAttribute("labels", Batches.labels(active));
        model.addAttribute("rows", ev.stream()
                .filter(e -> view.equals("overview") || e.getEventType().equals("DONATED"))
                .limit(20).toList());
        return "analytics";
    }
}
