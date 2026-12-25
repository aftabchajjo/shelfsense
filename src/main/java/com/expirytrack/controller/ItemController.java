package com.expirytrack.controller;

import com.expirytrack.model.Item;
import com.expirytrack.model.ItemPhoto;
import com.expirytrack.model.User;
import com.expirytrack.repo.ItemPhotoRepository;
import com.expirytrack.repo.ItemRepository;
import com.expirytrack.repo.StockEventRepository;
import com.expirytrack.repo.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Controller
public class ItemController {
    private static final List<String> CATEGORIES = List.of("Dairy", "Bakery", "Snacks", "Beverages",
            "Staples & Pulses", "Fruits & Veg", "Frozen", "Meat & Eggs", "Other");
    private static final List<String> UNITS = List.of("pcs", "kg", "litre");
    private static final int MAX_PHOTO_BYTES = 700_000;
    private final ItemRepository items;
    private final StockEventRepository events;
    private final ItemPhotoRepository photos;
    private final UserRepository users;

    public ItemController(ItemRepository items, StockEventRepository events,
                          ItemPhotoRepository photos, UserRepository users) {
        this.items = items;
        this.events = events;
        this.photos = photos;
        this.users = users;
    }

    // Returns the logged-in shop's id, or null if nobody is logged in
    private Long uid(HttpSession s) { return (Long) s.getAttribute("userId"); }

    private int alertDays(HttpSession s, Long uid) {
        Object cached = s.getAttribute("alertDays");
        if (cached instanceof Integer d && d > 0) return d;
        return users.findById(uid).map(User::getAlertDays).orElse(3);
    }

    private String normalizeCategory(String c) {
        return "Meat, Fish & Eggs".equals(c) ? "Meat & Eggs" : c;
    }

    // Checks the form data. Returns an error message, or null if everything is fine.
    private String validate(Item i) {
        i.setCategory(normalizeCategory(i.getCategory()));
        if (i.getName() == null || i.getName().isBlank()) return "Product name is required.";
        if (i.getCategory() == null || !CATEGORIES.contains(i.getCategory())) return "Please choose a category.";
        if (i.getQuantity() == null || i.getQuantity() <= 0) return "Quantity must be more than 0.";
        boolean pieces = i.getUnit() == null || i.getUnit().equals("pcs");
        if (pieces && i.getQuantity() != Math.rint(i.getQuantity()))
            return "Pieces must be a whole number. Choose kg or litre to use decimals.";
        if (i.getCost() != null && i.getCost() < 0) return "Purchase price cannot be negative.";
        if (i.getSellingPrice() != null && i.getSellingPrice() < 0) return "MRP cannot be negative.";
        if (i.getExpiryDate() == null) return "Please choose an expiry date.";
        return null;
    }

    // Cleans the data before saving
    private void tidy(Item i) {
        i.setName(i.getName().trim());
        String bc = i.getBarcode() == null ? "" : i.getBarcode().replaceAll("[^0-9A-Za-z-]", "").trim();
        i.setBarcode(bc.isEmpty() ? null : bc);
        String loc = i.getLocation() == null ? "" : i.getLocation().trim();
        i.setLocation(loc.isEmpty() ? null : loc);
        if (i.getUnit() == null || !UNITS.contains(i.getUnit())) i.setUnit("pcs");
        i.setQuantity(Math.round(i.getQuantity() * 100) / 100.0);
        if (i.getCost() == null) i.setCost(0.0);
        if (i.getSellingPrice() == null) i.setSellingPrice(i.getCost());   // no margin until an MRP is set
    }

    // What kind of picture is it? Looks at the first bytes of the file, not at its name.
    private static String typeOf(byte[] b) {
        if (b.length > 12) {
            if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return "image/jpeg";
            if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
            if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        }
        return null;
    }

    // Returns a message if the chosen picture cannot be used, or null if it is fine (or none was chosen)
    private String photoProblem(MultipartFile p) throws IOException {
        if (p == null || p.isEmpty()) return null;
        if (p.getSize() > MAX_PHOTO_BYTES) return "That picture is too big. Please choose a smaller one.";
        if (typeOf(p.getBytes()) == null) return "Please choose a JPEG, PNG or WebP picture.";
        return null;
    }

    private void savePhoto(Item item, MultipartFile p) throws IOException {
        byte[] bytes = p.getBytes();
        photos.save(new ItemPhoto(item.getId(), typeOf(bytes), bytes));
        item.setPhotoVersion(System.currentTimeMillis());
        items.save(item);
    }

    // "+ Batch": the new batch of the same product gets the same picture
    private void copyPhoto(Long fromId, Long uid, Item target) {
        items.findByIdAndUserId(fromId, uid)
                .filter(s -> s.getPhotoVersion() != null)
                .flatMap(s -> photos.findById(s.getId()))
                .ifPresent(p -> {
                    photos.save(new ItemPhoto(target.getId(), p.getContentType(), p.getData()));
                    target.setPhotoVersion(System.currentTimeMillis());
                    items.save(target);
                });
    }

    // Shows the form again with an error message (what the user typed is kept)
    private String formWithError(String title, Item item, String error, Model model) {
        model.addAttribute("error", error);
        model.addAttribute("item", item);
        model.addAttribute("categories", CATEGORIES);
        model.addAttribute("title", title);
        return "form";
    }

        // Products added before, used to suggest names (with their category, unit and active batches) in the add form
    private List<Map<String, String>> productList(Long uid) {
        Map<String, String> activeSummary = new HashMap<>();
        items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "").forEach(i -> {
            String k = Batches.key(i);
            String entry = i.getQuantityText() + " (exp " + i.getExpiryDate() + ")";
            activeSummary.merge(k, entry, (a, b) -> a + ", " + b);
        });
        Map<String, Map<String, String>> byName = new LinkedHashMap<>();
        items.findByUserId(uid).stream()
                .sorted((a, b) -> Long.compare(b.getId(), a.getId()))
                .forEach(i -> {
                    String k = Batches.key(i);
                    byName.putIfAbsent(k, Map.of(
                            "name", i.getName(),
                            "category", i.getCategory() == null ? "" : i.getCategory(),
                            "unit", i.getUnit() == null ? "pcs" : i.getUnit(),
                            "batches", activeSummary.getOrDefault(k, "")));
                });
        return new ArrayList<>(byName.values());
    }

    private String viewMode(HttpSession s, Long uid) {
        Object cached = s.getAttribute("viewMode");
        if (cached instanceof String m && ("quick".equals(m) || "detailed".equals(m))) return m;
        String m = users.findById(uid).map(User::getViewMode).orElse("detailed");
        s.setAttribute("viewMode", m);
        return m;
    }

    @GetMapping("/dashboard")
    public String dashboard(@RequestParam(defaultValue = "") String q,
                            @RequestParam(defaultValue = "") String category,
                            @RequestParam(defaultValue = "all") String filter,
                            @RequestParam(defaultValue = "expiry") String sort,
                            HttpSession session, Model model) {
        Long uid = uid(session);
        if (uid == null) return "redirect:/login";

        List<Item> active = items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", "");
        active.forEach(i -> i.setCategory(normalizeCategory(i.getCategory())));
        Item.applyAlertDays(active, alertDays(session, uid));
        Map<Long, String> batchLabels = Batches.labels(active);

        String needle = q.trim().toLowerCase();
        List<Item> base = active.stream()
                .filter(i -> needle.isEmpty()
                        || i.getName().toLowerCase().contains(needle)
                        || (i.getBarcode() != null && i.getBarcode().toLowerCase().contains(needle))
                        || (i.getLocation() != null && i.getLocation().toLowerCase().contains(needle)))
                .filter(i -> category.isEmpty() || normalizeCategory(category).equals(i.getCategory()))
                .toList();

        Map<String, Long> counts = new HashMap<>();
        for (String s : List.of("expired", "soon", "fresh")) {
            counts.put(s, base.stream().filter(i -> i.getState().equals(s)).count());
        }

        // Totals reflect the currently chosen category / search so numbers always match what you are viewing
        List<Item> atRisk = base.stream().filter(i -> !i.getState().equals("fresh")).toList();
        double totalMrp = base.stream().mapToDouble(Item::getMrpValue).sum();
        double totalPaid = base.stream().mapToDouble(Item::getValue).sum();
        double riskMrp = atRisk.stream().mapToDouble(Item::getMrpValue).sum();
        double riskPaid = atRisk.stream().mapToDouble(Item::getValue).sum();

        List<Item> shown = new ArrayList<>(base.stream().filter(i -> switch (filter) {
            case "expired", "soon", "fresh" -> i.getState().equals(filter);
            case "risk" -> !i.getState().equals("fresh");
            default -> true;                                                // "all" and "stock"
        }).toList());

        switch (sort) {
            case "newest" -> shown.sort((a, b) -> Long.compare(b.getId(), a.getId()));
            case "risk" -> shown.sort((a, b) -> Double.compare(b.getMrpValue(), a.getMrpValue()));
            case "name" -> shown.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            default -> {} // already ordered by expiryDate ascending
        }

        model.addAttribute("items", shown);
        model.addAttribute("counts", counts);
        model.addAttribute("totalMrp", totalMrp);
        model.addAttribute("totalPaid", totalPaid);
        model.addAttribute("totalMargin", totalMrp - totalPaid);
        model.addAttribute("riskMrp", riskMrp);
        model.addAttribute("riskPaid", riskPaid);
        model.addAttribute("riskMargin", riskMrp - riskPaid);
        model.addAttribute("batchLabels", batchLabels);
        model.addAttribute("categories", CATEGORIES);
        model.addAttribute("q", q);
        model.addAttribute("category", category);
        model.addAttribute("filter", filter);
        model.addAttribute("sort", sort);
        model.addAttribute("viewMode", viewMode(session, uid));
        return "dashboard";
    }

    @PostMapping("/api/view-mode")
    @ResponseBody
    public Map<String, Object> setViewMode(@RequestParam String mode, HttpSession session) {
        Long uid = uid(session);
        if (uid == null) return Map.of("ok", false);
        String clean = "quick".equals(mode) ? "quick" : "detailed";
        users.findById(uid).ifPresent(u -> {
            u.setViewMode(clean);
            users.save(u);
        });
        session.setAttribute("viewMode", clean);
        return Map.of("ok", true, "viewMode", clean);
    }

    @GetMapping("/add")
    public String addForm(@RequestParam(required = false) Long from, HttpSession session, Model model) {
        Long uid = uid(session);
        if (uid == null) return "redirect:/login";
        Item item = new Item();
        item.setQuantity(1.0);
        if (from != null) {   // "+ Batch": same product, new delivery. Name, category, unit and picture carry over.
            items.findByIdAndUserId(from, uid).ifPresent(src -> {
                item.setName(src.getName());
                item.setBarcode(src.getBarcode());
                item.setLocation(src.getLocation());
                item.setCategory(src.getCategory());
                item.setUnit(src.getUnit());
                if (src.getPhotoVersion() != null) {
                    item.setPhotoVersion(src.getPhotoVersion());
                    model.addAttribute("copyFrom", src.getId());
                    model.addAttribute("previewId", src.getId());
                }
            });
        }
        model.addAttribute("item", item);
        model.addAttribute("categories", CATEGORIES);
        model.addAttribute("title", "Add item");
        model.addAttribute("products", productList(uid));
        return "form";
    }

    @PostMapping("/add")
    public String add(@ModelAttribute Item form,
                      @RequestParam(value = "photo", required = false) MultipartFile photo,
                      @RequestParam(required = false) Long copyPhotoFrom,
                      HttpSession session, Model model, RedirectAttributes ra) throws IOException {
        Long uid = uid(session);
        if (uid == null) return "redirect:/login";
        String error = validate(form);
        if (error == null) error = photoProblem(photo);
        if (error != null) {
            form.setPhotoVersion(null);
            if (copyPhotoFrom != null) model.addAttribute("copyFrom", copyPhotoFrom);   // keep the "same picture" for the next try
            return formWithError("Add item", form, error, model);
        }
        tidy(form);

        // Same product, same expiry date, same unit AND same prices: it is the same delivery, so add to that batch.
        // A different price (new MRP) is a new batch.
        Item existing = items.findByUserIdAndStatusAndNameIgnoreCaseAndExpiryDate(
                        uid, "active", form.getName(), form.getExpiryDate()).stream()
                .filter(x -> Objects.equals(x.getUnit(), form.getUnit())
                        && Objects.equals(x.getCost(), form.getCost())
                        && Objects.equals(x.getSellingPrice(), form.getSellingPrice()))
                .findFirst().orElse(null);
        Item saved;
        if (existing != null) {
            existing.setQuantity(Math.round((existing.getQuantity() + form.getQuantity()) * 100) / 100.0);
            if (existing.getBarcode() == null && form.getBarcode() != null) existing.setBarcode(form.getBarcode());
            saved = items.save(existing);
            ra.addFlashAttribute("success", "Added to existing batch of " + existing.getName() + " (same expiry & price).");
        } else {
            boolean hasOtherBatch = !items.findByUserIdAndStatusAndNameContainingIgnoreCaseOrderByExpiryDate(uid, "active", form.getName())
                    .stream().filter(x -> Batches.key(x).equals(Batches.key(form))).toList().isEmpty();
            form.setId(null);
            form.setUserId(uid);
            form.setStatus("active");
            form.setPhotoVersion(null);
            saved = items.save(form);
            ra.addFlashAttribute("success", hasOtherBatch
                    ? "New batch created for " + saved.getName() + " (different expiry date or price)."
                    : "Item added.");
        }
        if (photo != null && !photo.isEmpty()) {
            savePhoto(saved, photo);
        } else if (copyPhotoFrom != null && saved.getPhotoVersion() == null) {
            copyPhoto(copyPhotoFrom, uid, saved);
        }
        return "redirect:/dashboard";
    }

    @GetMapping("/edit/{id}")
    public String editForm(@PathVariable Long id, HttpSession session, Model model) {
        Long uid = uid(session);
        if (uid == null) return "redirect:/login";
        Item item = items.findByIdAndUserId(id, uid).orElse(null);
        if (item == null) return "redirect:/dashboard";
        item.setCategory(normalizeCategory(item.getCategory()));
        model.addAttribute("item", item);
        model.addAttribute("categories", CATEGORIES);
        model.addAttribute("title", "Edit item");
        return "form";
    }

    @PostMapping("/edit/{id}")
    public String edit(@PathVariable Long id, @ModelAttribute Item form,
                       @RequestParam(value = "photo", required = false) MultipartFile photo,
                       @RequestParam(defaultValue = "false") boolean removePhoto,
                       HttpSession session, Model model, RedirectAttributes ra) throws IOException {
        Long uid = uid(session);
        if (uid == null) return "redirect:/login";
        String error = validate(form);
        if (error == null) error = photoProblem(photo);
        if (error != null) {
            form.setId(id);
            items.findByIdAndUserId(id, uid).ifPresent(x -> form.setPhotoVersion(x.getPhotoVersion()));
            return formWithError("Edit item", form, error, model);
        }
        tidy(form);
        Item item = items.findByIdAndUserId(id, uid).orElse(null);
        if (item != null) {
            item.copyFrom(form);
            items.save(item);
            if (removePhoto) {
                photos.deleteById(item.getId());
                item.setPhotoVersion(null);
                items.save(item);
            }
            if (photo != null && !photo.isEmpty()) savePhoto(item, photo);
        }
        ra.addFlashAttribute("success", "Item updated.");
        return "redirect:/dashboard";
    }

    @PostMapping("/delete/{id}")
    public String delete(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        Long uid = uid(session);
        if (uid == null) return "redirect:/login";
        items.findByIdAndUserId(id, uid).ifPresent(item -> {
            events.deleteByItemId(item.getId());      // its sale / waste / donation records go too
            photos.deleteById(item.getId());          // and its picture
            items.delete(item);
        });
        ra.addFlashAttribute("success", "Item deleted.");
        return "redirect:/dashboard";
    }

    @PostMapping("/restock/{id}")
    public String restock(@PathVariable Long id,
                          @RequestParam(defaultValue = "10") double addQty,
                          @RequestParam(defaultValue = "") String q,
                          @RequestParam(defaultValue = "") String category,
                          @RequestParam(defaultValue = "all") String filter,
                          @RequestParam(defaultValue = "expiry") String sort,
                          HttpSession session, RedirectAttributes ra) {
        Long uid = uid(session);
        if (uid == null) return "redirect:/login";
        Item item = items.findByIdAndUserId(id, uid).orElse(null);
        if (item != null && addQty > 0) {
            double clean = Math.round(addQty * 100) / 100.0;
            if ("pcs".equals(item.getUnit())) clean = Math.max(1, Math.rint(clean));
            item.setQuantity(Math.round(((item.getQuantity() == null ? 0 : item.getQuantity()) + clean) * 100) / 100.0);
            items.save(item);
            ra.addFlashAttribute("success", "Restocked +" + Item.num(clean) + " " + item.getUnitLabel() + " of " + item.getName() + ".");
        }
        if (!q.isEmpty()) ra.addAttribute("q", q);
        if (!category.isEmpty()) ra.addAttribute("category", category);
        if (!"all".equals(filter)) ra.addAttribute("filter", filter);
        if (!"expiry".equals(sort)) ra.addAttribute("sort", sort);
        return "redirect:/dashboard";
    }
}
