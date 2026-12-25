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

import java.net.InetAddress;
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
import java.util.regex.Pattern;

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

    private static String normalizeCategory(String c) {
        if (c == null || c.isBlank()) return "Other";
        return "Meat, Fish & Eggs".equals(c) ? "Meat & Eggs" : c;
    }

    /**
     * Looks up a scanned barcode across:
     * 1. Your own shop's saved items (remembers your exact edits & photo)
     * 2. Shared ShelfSense catalog
     * 3. Open Food Facts (global + India) + UPCitemdb (for clean studio images & accurate titles)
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

        // Step 1a: Shop memory
        Optional<Item> own = items.findFirstByUserIdAndBarcodeOrderByIdDesc(uid, code);
        if (own.isPresent()) {
            Item item = own.get();
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "shop");
            res.put("barcode", code);
            res.put("name", item.getName());
            res.put("category", normalizeCategory(item.getCategory()));
            res.put("unit", item.getUnit() == null ? "pcs" : item.getUnit());
            if (item.getPhotoVersion() != null) {
                res.put("photoId", item.getId());
                res.put("photoVersion", item.getPhotoVersion());
            } else {
                String img = findCleanOnlineImage(code);
                if (img != null) res.put("imageUrl", proxyUrl(img));
            }
            return ResponseEntity.ok(res);
        }

        // Step 1b: Shared ShelfSense catalog
        Optional<Item> shared = items.findFirstByBarcodeOrderByIdDesc(code);
        if (shared.isPresent()) {
            Item item = shared.get();
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "catalog");
            res.put("barcode", code);
            res.put("name", item.getName());
            res.put("category", normalizeCategory(item.getCategory()));
            res.put("unit", item.getUnit() == null ? "pcs" : item.getUnit());
            String img = findCleanOnlineImage(code);
            if (img != null) res.put("imageUrl", proxyUrl(img));
            return ResponseEntity.ok(res);
        }

        // Step 2: Online lookup (Open Food Facts + UPCitemdb studio photo/metadata fallback)
        Map<String, Object> upc = fetchFromUpcItemDb(code);
        Map<String, Object> off = fetchFromOpenFoodFacts(code, "world");
        if (off == null && code.startsWith("890")) {
            off = fetchFromOpenFoodFacts(code, "in");
        }

        if (off != null) {
            // Prefer clean studio image from UPCitemdb if available, otherwise Open Food Facts front image
            if (upc != null && upc.get("rawImage") != null) {
                off.put("imageUrl", proxyUrl((String) upc.get("rawImage")));
            }
            off.remove("rawImage");
            return ResponseEntity.ok(off);
        }

        if (upc != null) {
            if (upc.get("rawImage") != null) {
                upc.put("imageUrl", proxyUrl((String) upc.get("rawImage")));
            }
            upc.remove("rawImage");
            return ResponseEntity.ok(upc);
        }

        return ResponseEntity.ok(Map.of("found", false, "barcode", code));
    }

    /**
     * Downloads an external https:// product picture on the server (validating public host & image magic bytes).
     */
    @GetMapping("/api/barcode/photo")
    public ResponseEntity<byte[]> proxyProductPhoto(@RequestParam String url, HttpSession session) {
        if (session.getAttribute("userId") == null) {
            return ResponseEntity.status(401).build();
        }
        if (!isSafePublicHttpsUrl(url)) {
            return ResponseEntity.badRequest().build();
        }
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(API_TIMEOUT)
                    .header("User-Agent", "ShelfSense/1.0 (Retail Expiry Tracker)")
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

    private static String proxyUrl(String rawImageUrl) {
        return "/api/barcode/photo?url=" + URLEncoder.encode(rawImageUrl, StandardCharsets.UTF_8);
    }

    private String findCleanOnlineImage(String code) {
        Map<String, Object> upc = fetchFromUpcItemDb(code);
        if (upc != null && upc.get("rawImage") != null) return (String) upc.get("rawImage");
        Map<String, Object> off = fetchFromOpenFoodFacts(code, "world");
        if (off != null && off.get("rawImage") != null) return (String) off.get("rawImage");
        return null;
    }

    private Map<String, Object> fetchFromOpenFoodFacts(String code, String subdomain) {
        try {
            String url = "https://" + subdomain + ".openfoodfacts.org/api/v2/product/" + code
                    + ".json?fields=product_name_en,product_name,generic_name_en,brands,categories,categories_tags,"
                    + "pnns_groups_1,pnns_groups_2,quantity,selected_images,image_front_url";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(API_TIMEOUT)
                    .header("User-Agent", "ShelfSense/1.0 (Retail Expiry Tracker)")
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200 || resp.body() == null) return null;

            JsonNode root = json.readTree(resp.body());
            if (root.path("status").asInt(0) != 1) return null;

            JsonNode product = root.path("product");
            String rawEn = text(product, "product_name_en");
            String rawDefault = text(product, "product_name");
            String rawName = !rawEn.isEmpty() ? rawEn : rawDefault;
            if (rawName.isEmpty()) rawName = text(product, "generic_name_en");

            String brands = text(product, "brands");
            String size = cleanSize(text(product, "quantity"));
            String fullName = buildProductName(brands, rawName, size);
            if (fullName.isEmpty()) return null;

            StringBuilder tax = new StringBuilder();
            JsonNode tags = product.path("categories_tags");
            if (tags.isArray()) {
                for (JsonNode t : tags) tax.append(' ').append(t.asText(""));
            }
            tax.append(' ').append(text(product, "categories"))
               .append(' ').append(text(product, "pnns_groups_1"))
               .append(' ').append(text(product, "pnns_groups_2"))
               .append(' ').append(fullName);

            String category = mapCategory(tax.toString());

            // Only pick clean high-res front display photo (avoid blurry 100px small thumbs & random back labels)
            String frontEn = product.path("selected_images").path("front").path("display").path("en").asText("");
            String frontUrl = text(product, "image_front_url");
            String rawImage = isSafePublicHttpsUrl(frontEn) ? frontEn
                    : isSafePublicHttpsUrl(frontUrl) ? frontUrl : "";

            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "openfoodfacts");
            res.put("barcode", code);
            res.put("name", fullName);
            res.put("category", category);
            res.put("unit", "pcs");
            if (!rawImage.isEmpty()) {
                res.put("rawImage", rawImage);
                res.put("imageUrl", proxyUrl(rawImage));
            }
            return res;
        } catch (Exception ignored) {
            return null;
        }
    }

    private Map<String, Object> fetchFromUpcItemDb(String code) {
        try {
            String url = "https://api.upcitemdb.com/prod/trial/lookup?upc=" + code;
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(API_TIMEOUT)
                    .header("Accept", "application/json")
                    .header("User-Agent", "ShelfSense/1.0 (Retail Expiry Tracker)")
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200 || resp.body() == null) return null;

            JsonNode root = json.readTree(resp.body());
            JsonNode itemsNode = root.path("items");
            if (!itemsNode.isArray() || itemsNode.isEmpty()) return null;

            JsonNode first = itemsNode.get(0);
            String title = cleanTitle(text(first, "title"));
            String brand = text(first, "brand");
            String size = cleanSize(text(first, "size"));
            String fullName = buildProductName(brand, title, size);
            if (fullName.isEmpty()) return null;

            String catContext = text(first, "category") + " " + text(first, "description") + " " + fullName;
            String category = mapCategory(catContext);

            String rawImage = "";
            JsonNode imgs = first.path("images");
            if (imgs.isArray()) {
                for (JsonNode im : imgs) {
                    String candidate = im.asText("").trim();
                    if (isSafePublicHttpsUrl(candidate)) {
                        rawImage = candidate;
                        break;
                    }
                }
            }

            Map<String, Object> res = new LinkedHashMap<>();
            res.put("found", true);
            res.put("source", "upcitemdb");
            res.put("barcode", code);
            res.put("name", fullName);
            res.put("category", category);
            res.put("unit", "pcs");
            if (!rawImage.isEmpty()) res.put("rawImage", rawImage);
            return res;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isSafePublicHttpsUrl(String url) {
        if (url == null || !url.startsWith("https://") || url.length() > 800) return false;
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            if (host == null || host.equalsIgnoreCase("localhost") || host.endsWith(".local")) return false;
            InetAddress addr = InetAddress.getByName(host);
            return !addr.isAnyLocalAddress() && !addr.isLoopbackAddress()
                    && !addr.isLinkLocalAddress() && !addr.isSiteLocalAddress();
        } catch (Exception e) {
            return false;
        }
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

    private static String cleanTitle(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replaceAll("\\s+", " ").replaceAll("\\s*[-|,]+\\s*$", "").trim();
        if (cleaned.length() > 55) cleaned = cleaned.substring(0, 52).trim() + "...";
        return cleaned;
    }

    private static String cleanSize(String rawSize) {
        if (rawSize == null || rawSize.isBlank()) return "";
        String s = rawSize.replace(',', '.').replaceAll("\\s+", " ").trim();
        if (s.contains(" - ")) s = s.substring(0, s.indexOf(" - ")).trim();
        return s.length() > 16 ? "" : s;
    }

    private static String buildProductName(String brands, String name, String size) {
        String brand = brands.contains(",") ? brands.substring(0, brands.indexOf(',')).trim() : brands.trim();
        String base = cleanTitle(name);
        if (!brand.isEmpty() && !base.toLowerCase().contains(brand.toLowerCase())) {
            base = base.isEmpty() ? brand : brand + " " + base;
        }
        if (!base.isEmpty() && !size.isEmpty() && !base.toLowerCase().contains(size.toLowerCase())) {
            base = base + " (" + size + ")";
        }
        return base.length() > 62 ? base.substring(0, 59).trim() + "..." : base.trim();
    }

    // Strict priority + word-boundary matching so items do not fall into the wrong category
    static String mapCategory(String rawContext) {
        String all = " " + rawContext.toLowerCase().replace('-', ' ').replace('_', ' ').replace(':', ' ') + " ";

        if (hasWord(all, "frozen", "ice cream", "kulfi", "sorbet", "gelato", "popsicle", "nuggets", "french fries"))
            return "Frozen";
        if (hasWord(all, "beverage", "beverages", "drink", "drinks", "juice", "soda", "cola", "pepsi", "sprite",
                "fanta", "frooti", "maaza", "tea", "chai", "coffee", "water", "lassi", "buttermilk", "chaas",
                "milkshake", "squash", "sharbat", "energy drink", "soft drink"))
            return "Beverages";
        if (hasWord(all, "snack", "snacks", "chip", "chips", "crisps", "namkeen", "bhujia", "mixture", "sev",
                "papad", "panipuri", "pani puri", "golgappa", "farsan", "khakhra", "murukku", "kurkure", "lays",
                "chocolate", "chocolates", "candy", "candies", "confectionery", "wafer", "wafers", "popcorn",
                "noodle", "noodles", "maggi", "yippee", "pasta", "macaroni", "makhana", "samosa", "nachos", "peanut"))
            return "Snacks";
        if (hasWord(all, "bakery", "bread", "breads", "biscuit", "biscuits", "cookie", "cookies", "rusk",
                "toast", "cake", "cakes", "pastry", "pastries", "muffin", "croissant", "bun", "buns", "pav",
                "khari", "brownie", "donut"))
            return "Bakery";
        if (hasWord(all, "dairy", "milk", "dahi", "curd", "yogurt", "yoghurt", "paneer", "cheese",
                "butter", "cream", "cheddar", "mozzarella", "condensed milk"))
            return "Dairy";
        if (hasWord(all, "meat", "meats", "fish", "seafood", "egg", "eggs", "poultry", "chicken",
                "mutton", "sausage", "salami", "bacon", "tuna", "salmon", "prawn"))
            return "Meat & Eggs";
        if (hasWord(all, "fruit", "fruits", "vegetable", "vegetables", "produce", "fresh tomato",
                "fresh onion", "fresh potato", "apple", "banana", "spinach"))
            return "Fruits & Veg";
        if (hasWord(all, "rice", "flour", "atta", "maida", "suji", "rava", "besan", "poha", "oats",
                "pulse", "pulses", "lentil", "lentils", "dal", "rajma", "chole", "chana", "moong", "toor",
                "urad", "cooking oil", "sunflower oil", "mustard oil", "ghee", "sugar", "jaggery", "salt",
                "spice", "spices", "masala", "turmeric", "chilli", "chili", "chile", "pepper", "condiment",
                "condiments", "sauce", "sauces", "ketchup", "mayonnaise", "vinegar", "jam", "honey",
                "pickle", "achar", "peanut butter", "cereal", "cornflakes", "muesli", "vermicelli", "soy"))
            return "Staples & Pulses";
        return "Other";
    }

    private static boolean hasWord(String haystack, String... terms) {
        for (String t : terms) {
            if (Pattern.compile("\\b" + Pattern.quote(t) + "\\b").matcher(haystack).find()) {
                return true;
            }
        }
        return false;
    }
}
