package com.expirytrack.model;

import jakarta.persistence.*;
import java.time.LocalDate;

// One line in the stock diary: "sold 2 kg", "wasted 1 pcs", "donated 3 L"
@Entity
@Table(name = "stock_events")
public class StockEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    private Long itemId;           // the item this record belongs to
    private String itemName;
    private String category;
    private String eventType;      // SOLD / WASTED / DONATED
    @Column(name = "qty")
    private Double quantity;
    private String unit = "pcs";
    private double revenue;        // money received (only for SOLD)
    private double costValue;      // what those units cost the shop (purchase price)
    private LocalDate eventDate = LocalDate.now();

    public StockEvent() {}
    public StockEvent(Long userId, Long itemId, String itemName, String category, String eventType,
                      double quantity, String unit, double revenue, double costValue) {
        this.userId = userId;
        this.itemId = itemId;
        this.itemName = itemName;
        this.category = category;
        this.eventType = eventType;
        this.quantity = quantity;
        this.unit = unit;
        this.revenue = revenue;
        this.costValue = costValue;
    }

    public double getMargin() { return revenue - costValue; }

    public String getLabel() {
        return eventType.equals("SOLD") ? "Sold" : eventType.equals("WASTED") ? "Wasted" : "Donated / Used";
    }

    public String getQuantityText() { return Item.num(getQuantity()) + " " + Item.unitLabel(unit); }

    public String getAmountText() {
        if (eventType.equals("SOLD")) return String.format("Revenue ₹%.2f · Margin ₹%.2f", revenue, getMargin());
        if (eventType.equals("WASTED")) return String.format("Loss ₹%.2f", costValue);
        return String.format("Value ₹%.2f at cost", costValue);
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Long getItemId() { return itemId; }
    public String getItemName() { return itemName; }
    public String getCategory() { return category; }
    public String getEventType() { return eventType; }
    public double getQuantity() { return quantity == null ? 0 : quantity; }
    public String getUnit() { return unit; }
    public double getRevenue() { return revenue; }
    public double getCostValue() { return costValue; }
    public LocalDate getEventDate() { return eventDate; }
}
