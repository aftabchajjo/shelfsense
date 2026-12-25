package com.expirytrack.config;

import com.expirytrack.model.Item;
import com.expirytrack.model.StockEvent;
import com.expirytrack.model.User;
import com.expirytrack.repo.ItemRepository;
import com.expirytrack.repo.StockEventRepository;
import com.expirytrack.repo.UserRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

// Creates a sample demo shop ("GreenMart Demo") so anyone can test ShelfSense in 1 click.
@Component
public class DemoDataRunner implements ApplicationRunner {
    public static final String DEMO_EMAIL = "demo@shelfsense.app";

    private final UserRepository users;
    private final ItemRepository items;
    private final StockEventRepository events;
    private final PasswordEncoder encoder;

    public DemoDataRunner(UserRepository users, ItemRepository items,
                          StockEventRepository events, PasswordEncoder encoder) {
        this.users = users;
        this.items = items;
        this.events = events;
        this.encoder = encoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureDemoUser();
    }

    public User ensureDemoUser() {
        User demo = users.findByEmail(DEMO_EMAIL).orElseGet(() -> {
            User u = new User("GreenMart Demo", DEMO_EMAIL, encoder.encode("Demo1234"));
            u.setSecurityQuestion(User.QUESTIONS.get(0));
            u.setSecurityAnswerHash(encoder.encode("demo"));
            u.setAlertDays(3);
            return users.save(u);
        });

        if (items.findByUserId(demo.getId()).isEmpty()) {
            LocalDate today = LocalDate.now();
            List<Item> sample = List.of(
                    item(demo.getId(), "Amul Taaza Toned Milk (1 L)", "Dairy", "8901262010016", "Fridge", 4, "pcs", 48, 54, today.minusDays(1)),
                    item(demo.getId(), "Britannia Brown Bread", "Bakery", "8901063092617", "Rack A", 6, "pcs", 40, 50, today.plusDays(1)),
                    item(demo.getId(), "Mother Dairy Dahi (400 g)", "Dairy", "8901648021011", "Fridge", 5, "pcs", 36, 45, today.plusDays(2)),
                    item(demo.getId(), "Lay's Magic Masala (50 g)", "Snacks", "8901491101837", "Counter", 18, "pcs", 16, 20, today.plusDays(45)),
                    item(demo.getId(), "Parle-G Gold Biscuits", "Bakery", "8901719125485", "Rack B", 24, "pcs", 16, 20, today.plusDays(90)),
                    item(demo.getId(), "Coca-Cola (750 ml)", "Beverages", "5449000000996", "Fridge", 12, "pcs", 32, 40, today.plusDays(120)),
                    item(demo.getId(), "Fortune Sunflower Oil (1 L)", "Staples & Pulses", "8901595360215", "Shelf 1", 8, "pcs", 130, 150, today.plusDays(150))
            );
            items.saveAll(sample);

            if (events.findByUserIdOrderByEventDateDescIdDesc(demo.getId()).isEmpty()) {
                events.saveAll(List.of(
                        new StockEvent(demo.getId(), null, "Amul Butter (100 g)", "Dairy", "SOLD", 5, "pcs", 280, 240),
                        new StockEvent(demo.getId(), null, "Fresh Paneer (200 g)", "Dairy", "WASTED", 2, "pcs", 0, 140),
                        new StockEvent(demo.getId(), null, "Harvest Gold Bread", "Bakery", "DONATED", 3, "pcs", 0, 105)
                ));
            }
        }
        return demo;
    }

    private static Item item(Long uid, String name, String cat, String barcode, String location,
                             double qty, String unit, double cost, double mrp, LocalDate expiry) {
        Item i = new Item();
        i.setUserId(uid);
        i.setName(name);
        i.setCategory(cat);
        i.setBarcode(barcode);
        i.setLocation(location);
        i.setQuantity(qty);
        i.setUnit(unit);
        i.setCost(cost);
        i.setSellingPrice(mrp);
        i.setExpiryDate(expiry);
        i.setStatus("active");
        return i;
    }
}
