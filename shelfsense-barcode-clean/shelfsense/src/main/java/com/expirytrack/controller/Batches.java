package com.expirytrack.controller;

import com.expirytrack.model.Item;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// Names the batches of a product. The price does not matter, only the description (the name).
public final class Batches {
    private Batches() {}

    public static String key(Item i) { return i.getName().trim().toLowerCase(); }

    // The earliest expiry date is b1, the next is b2 and so on. A product with only one batch gets no label.
    public static Map<Long, String> labels(List<Item> items) {
        Map<Long, String> out = new HashMap<>();
        items.stream().collect(Collectors.groupingBy(Batches::key)).values().forEach(group -> {
            if (group.size() < 2) return;
            List<Item> sorted = group.stream()
                    .sorted(Comparator.comparing(Item::getExpiryDate).thenComparing(Item::getId)).toList();
            for (int n = 0; n < sorted.size(); n++) {
                out.put(sorted.get(n).getId(), "b" + (n + 1));
            }
        });
        return out;
    }
}
