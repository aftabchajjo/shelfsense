package com.expirytrack.controller;

import com.expirytrack.model.Item;
import com.expirytrack.repo.ItemRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@RestController
public class BarcodeController {
    private static final Duration API_TIMEOUT = Duration.ofSeconds(4);
    private static final int MAX_REMOTE_IMAGE_BYTES = 5_000_000;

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
     * 1. Check your own database first (remembers name, category, unit and saved photo).
     * 2. If not saved yet, ask the free Open Food Facts product database for name, category and photo.
     * Purchase price, MRP and expiry date are always entered by the user for each new batch.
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
            res.put("category", item.getCategory() == null ? "Other" : item.getCategory());
            res.put("unit", item.getUnit() == null ? "pcs" : item.getUnit());
            if (item.getPhotoVersion() != null) {
                res.put("photoId", item.getId());
                res.put("photoVersion", item.getPhotoVersion());
            } else {
                // If saved before without a picture, check if Open Food Facts has one
                Map<String, Object> off = fetchFromOpenFoodFacts(code);
                if (off != null && off.get("imageUrl") != null) {
                    res.put("imageUrl", off.get("imageUrl"));
                }
            }
            return ResponseEntity.ok(res);
        }

        // Step 1b: Has another shop in ShelfSense already named this barcode?
        Optional<Item> shared = items.findFirstByBarcodeOrderByIdDesc(code);
        if (shared.isPresent()) {
            Item item = shared.get();
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "catalog");
            res.put("barcode", code);
            res.put("name", item.getName());
            res.put("category", item.getCategory() == null ? "Other" : item.getCategory());
            res.put("unit", item.getUnit() == null ? "pcs" : item.getUnit());
            Map<String, Object> off = fetchFromOpenFoodFacts(code);
            if (off != null && off.get("imageUrl") != null) {
                res.put("imageUrl", off.get("imageUrl"));
            }
            return ResponseEntity.ok(res);
        }

        // Step 2: Ask Open Food Facts (free, no API key needed)
        Map<String, Object> off = fetchFromOpenFoodFacts(code);
        if (off != null) {
            return ResponseEntity.ok(off);
        }

        return ResponseEntity.ok(Map.of("found", false, "barcode", code));
    }

    /**
     * Downloads a product picture from Open Food Facts on the server so the browser
     * can preview and attach it to the form without CORS errors.
     */
    @GetMapping("/api/barcode/photo")
    public ResponseEntity<byte[]> proxyProductPhoto(@RequestParam String url, HttpSession session) {
        if (session.getAttribute("userId") == null) {
            return ResponseEntity.status(401).build();
        }
        if (url == null || (!url.startsWith("https://images.openfoodfacts.org/")
                && !url.startsWith("https://static.openfoodfacts.org/"))) {
            return ResponseEntity.badRequest().build();
        }
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(API_TIMEOUT)
                    .header("User-Agent", "ShelfSense/1.0 (Student Expiry Tracker)")
                    .GET()
                    .build();
            HttpResponse<byte[]> resp = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() != 200 || resp.body() == null
                    || resp.body().length == 0 || resp.body().length > MAX_REMOTE_IMAGE_BYTES) {
                return ResponseEntity.notFound().build();
            }
            String mime = imageTypeOf(resp.body());
            if (mime == null) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(mime))
                    .body(resp.body());
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }

    private Map<String, Object> fetchFromOpenFoodFacts(String code) {
        try {
            String url = "https://world.openfoodfacts.org/api/v2/product/" + code
                    + ".json?fields=product_name,product_name_en,brands,categories,categories_tags,"
                    + "pnns_groups_1,pnns_groups_2,quantity,image_front_small_url,image_front_url,image_url";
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

            String category = mapCategory(product, fullName);

            String rawImage = firstAllowedImage(
                    text(product, "image_front_small_url"),
                    text(product, "image_front_url"),
                    text(product, "image_url"));

            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "openfoodfacts");
            res.put("barcode", code);
            res.put("name", fullName);
            res.put("category", category);
            res.put("unit", "pcs");
            if (!rawImage.isEmpty()) {
                res.put("imageUrl", "/api/barcode/photo?url=" + URLEncoder.encode(rawImage, StandardCharsets.UTF_8));
            }
            return res;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String firstAllowedImage(String... candidates) {
        for (String c : candidates) {
            if (c.startsWith("https://images.openfoodfacts.org/")
                    || c.startsWith("https://static.openfoodfacts.org/")) {
                return c;
            }
        }
        return "";
    }

    private static String imageTypeOf(byte[] b) {
        if (b.length > 12) {
            if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return "image/jpeg";
            if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
            if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        }
        return null;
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

    private static String mapCategory(JsonNode product, String fullName) {
        StringBuilder joined = new StringBuilder();
        JsonNode tags = product.path("categories_tags");
        if (tags.isArray()) {
            for (JsonNode t : tags) {
                joined.append(' ').append(t.asText("").toLowerCase());
            }
        }
        joined.append(' ').append(text(product, "categories").toLowerCase());
        joined.append(' ').append(text(product, "pnns_groups_1").toLowerCase());
        joined.append(' ').append(text(product, "pnns_groups_2").toLowerCase());
        joined.append(' ').append(fullName.toLowerCase());

        String all = joined.toString();
        if (containsAny(all, "dairy", "milk", "cheese", "yogurt", "yoghurt", "butter", "ghee", "paneer", "curd", "lassi", "buttermilk", "cream"))
            return "Dairy";
        if (containsAny(all, "bakery", "bread", "biscuit", "cake", "pastry", "pastries", "cookie", "rusk", "bun", "croissant", "muffin", "toast"))
            return "Bakery";
        if (containsAny(all, "snack", "chip", "namkeen", "chocolate", "candy", "candies", "noodle", "sweet", "wafer", "cracker", "popcorn", "bhujia", "confectionery", "sugary"))
            return "Snacks";
        if (containsAny(all, "beverage", "drink", "juice", "soda", "tea", "coffee", "water", "cola", "energy-drink", "soft-drink", "squash"))
            return "Beverages";
        if (containsAny(all, "rice", "flour", "atta", "pulse", "lentil", "dal", "spice", "oil", "sugar", "salt", "pasta", "cereal", "grain", "condiment", "sauce", "ketchup", "jam", "honey", "pickle", "masala", "oats", "besan"))
            return "Staples & Pulses";
        if (containsAny(all, "fruit", "vegetable", "produce"))
            return "Fruits & Veg";
        if (containsAny(all, "frozen", "ice-cream", "ice_cream", "ice cream", "kulfi", "sorbet"))
            return "Frozen";
        if (containsAny(all, "meat", "fish", "seafood", "egg", "poultry", "chicken", "mutton", "sausage"))
            return "Meat, Fish & Eggs";
        return "Other";
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }
}
