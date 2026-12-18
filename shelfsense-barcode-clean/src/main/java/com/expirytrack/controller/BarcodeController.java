package com.expirytrack.controller;

import com.expirytrack.model.Item;
import com.expirytrack.repo.ItemRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@RestController
public class BarcodeController {
    private static final Duration API_TIMEOUT = Duration.ofSeconds(4);

    private final ItemRepository items;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(API_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public BarcodeController(ItemRepository items, ObjectMapper json) {
        this.items = items;
        this.json = json;
    }

    /**
     * Looks up a scanned barcode in 2 steps:
     * 1. Check your own database first (fastest, works for local items & remembers prices/photo).
     * 2. If not saved yet, ask the free Open Food Facts product database on the internet.
     */
    @GetMapping("/api/barcode/{rawCode}")
    public ResponseEntity<Map<String, Object>> lookup(@PathVariable String rawCode, HttpSession session) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) {
            return ResponseEntity.status(401).body(Map.of("found", false, "error", "Please log in again."));
        }

        String code = rawCode == null ? "" : rawCode.replaceAll("[^0-9A-Za-z-]", "");
        if (code.length() < 4) {
            return ResponseEntity.ok(Map.of("found", false, "barcode", code));
        }

        // Step 1a: Has THIS shop already saved an item with this barcode?
        Optional<Item> own = items.findFirstByUserIdAndBarcodeOrderByIdDesc(uid, code);
        if (own.isPresent()) {
            Item item = own.get();
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "shop");
            res.put("barcode", code);
            res.put("name", item.getName());
            res.put("category", item.getCategory() == null ? "" : item.getCategory());
            res.put("unit", item.getUnit() == null ? "pcs" : item.getUnit());
            if (item.getCost() != null) res.put("cost", item.getCost());
            if (item.getSellingPrice() != null) res.put("sellingPrice", item.getSellingPrice());
            if (item.getPhotoVersion() != null) {
                res.put("photoId", item.getId());
                res.put("photoVersion", item.getPhotoVersion());
            }
            return ResponseEntity.ok(res);
        }

        // Step 1b: Has another shop in ShelfSense already named this barcode? (only share name/category/unit, never prices)
        Optional<Item> shared = items.findFirstByBarcodeOrderByIdDesc(code);
        if (shared.isPresent()) {
            Item item = shared.get();
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "catalog");
            res.put("barcode", code);
            res.put("name", item.getName());
            res.put("category", item.getCategory() == null ? "" : item.getCategory());
            res.put("unit", item.getUnit() == null ? "pcs" : item.getUnit());
            return ResponseEntity.ok(res);
        }

        // Step 2: Ask Open Food Facts (free, no API key needed)
        Map<String, Object> off = fetchFromOpenFoodFacts(code);
        if (off != null) {
            return ResponseEntity.ok(off);
        }

        return ResponseEntity.ok(Map.of("found", false, "barcode", code));
    }

    private Map<String, Object> fetchFromOpenFoodFacts(String code) {
        try {
            String url = "https://world.openfoodfacts.org/api/v2/product/" + code
                    + ".json?fields=product_name,product_name_en,brands,categories_tags,quantity";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(API_TIMEOUT)
                    .header("User-Agent", "ShelfSense/1.0 (Student Expiry Tracker)")
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200 || resp.body() == null) return null;

            JsonNode root = json.readTree(resp.body());
            if (root.path("status").asInt(0) != 1) return null;

            JsonNode product = root.path("product");
            String rawName = text(product, "product_name");
            if (rawName.isEmpty()) rawName = text(product, "product_name_en");
            String brands = text(product, "brands");
            String size = text(product, "quantity");

            String fullName = buildProductName(brands, rawName, size);
            if (fullName.isEmpty()) return null;

            String category = mapCategory(product.path("categories_tags"));

            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "openfoodfacts");
            res.put("barcode", code);
            res.put("name", fullName);
            res.put("category", category);
            res.put("unit", "pcs");
            return res;
        } catch (Exception ignored) {
            // If Open Food Facts times out or is unreachable, let the user type details manually
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isTextual() ? v.asText("").trim() : "";
    }

    private static String buildProductName(String brands, String name, String size) {
        String brand = brands.contains(",") ? brands.substring(0, brands.indexOf(',')).trim() : brands;
        String base = name;
        if (!brand.isEmpty() && !base.toLowerCase().contains(brand.toLowerCase())) {
            base = base.isEmpty() ? brand : brand + " " + base;
        }
        if (!base.isEmpty() && !size.isEmpty() && !base.toLowerCase().contains(size.toLowerCase())) {
            base = base + " (" + size + ")";
        }
        return base.trim();
    }

    private static String mapCategory(JsonNode tags) {
        if (!tags.isArray()) return "";
        StringBuilder joined = new StringBuilder();
        for (JsonNode t : tags) {
            joined.append(' ').append(t.asText("").toLowerCase());
        }
        String all = joined.toString();
        if (containsAny(all, "dairy", "milk", "cheese", "yogurt", "yoghurt", "butter", "ghee", "paneer", "curd"))
            return "Dairy";
        if (containsAny(all, "bakery", "bread", "biscuit", "cake", "pastry", "cookie", "rusk"))
            return "Bakery";
        if (containsAny(all, "snack", "chip", "namkeen", "chocolate", "candy", "noodle", "sweet", "cracker", "wafer"))
            return "Snacks";
        if (containsAny(all, "beverage", "drink", "juice", "soda", "tea", "coffee", "water", "cola", "energy-drink"))
            return "Beverages";
        if (containsAny(all, "rice", "flour", "atta", "pulse", "lentil", "dal", "spice", "oil", "sugar", "salt", "pasta", "cereal", "grain", "condiment", "sauce"))
            return "Staples & Pulses";
        if (containsAny(all, "fruit", "vegetable", "produce"))
            return "Fruits & Veg";
        if (containsAny(all, "frozen", "ice-cream", "ice_cream"))
            return "Frozen";
        if (containsAny(all, "meat", "fish", "seafood", "egg", "poultry", "chicken"))
            return "Meat, Fish & Eggs";
        return "";
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }
}
