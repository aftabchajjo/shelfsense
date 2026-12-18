package com.expirytrack.model;

import jakarta.persistence.*;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

@Entity
@Table(name = "items")
public class Item {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long userId;
    private String name;
    private String category;
    private String barcode;              // EAN / UPC barcode printed on the pack (optional)
    private String location;             // shelf / storage spot (e.g. Fridge, Rack A)
    @Column(name = "qty")
    private Double quantity = 1.0;       // decimals are allowed for kg and litre
    private String unit = "pcs";         // pcs, kg or litre
    private Double cost;                 // purchase price per unit: what the shop paid
    private Double sellingPrice;         // MRP: what the customer pays per unit
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate expiryDate;
    private String status = "active";    // active, or closed when all of it is gone
    private LocalDate closedAt;
    private String seenState;            // alert level the owner has already reviewed
    private Long photoVersion;           // changes whenever the picture changes (null = no picture)
    @Transient
    private int alertDays = 3;           // loaded from the shop's Settings (default 3 days)

    // 10 -> "10", 2.5 -> "2.5", 0.25 -> "0.25"
    public static String num(double v) {
        String s = String.format(Locale.ENGLISH, "%.2f", v);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    public static String unitLabel(String unit) {
        return "kg".equals(unit) ? "kg" : "litre".equals(unit) ? "L" : "pcs";
    }

    // ----- values worked out from the fields above (not stored in the database) -----
    public long getDaysLeft() { return ChronoUnit.DAYS.between(LocalDate.now(), expiryDate); }

    public String getState() {
        long d = getDaysLeft();
        return d < 0 ? "expired" : d <= alertDays ? "soon" : "fresh";
    }

    public static List<Item> applyAlertDays(List<Item> list, int days) {
        int safe = days > 0 ? days : 3;
        for (Item item : list) item.setAlertDays(safe);
        return list;
    }

    // "3 days left", "1 day left", "Expired 26 days ago"
    public String getDueText() {
        long d = getDaysLeft();
        if (d < 0) return "Expired " + (-d) + (d == -1 ? " day ago" : " days ago");
        if (d == 0) return "Expires today";
        return d == 1 ? "1 day left" : d + " days left";
    }

    // True when the item needs attention and the owner has not reviewed this alert level yet.
    // If an item goes from "soon" to "expired" it becomes unread again.
    public boolean isUnreadAlert() {
        String s = getState();
        return !s.equals("fresh") && !s.equals(seenState);
    }

    private double paid() { return cost == null ? 0 : cost; }
    private double mrp() { return sellingPrice != null ? sellingPrice : paid(); }
    private double units() { return quantity == null ? 0 : quantity; }

    public String getUnitLabel() { return unitLabel(unit); }
    public String getQuantityText() { return num(units()) + " " + getUnitLabel(); }   // "2.5 kg", "10 pcs"

    public double getValue() { return paid() * units(); }                // what the stock cost you
    public double getMrp() { return mrp(); }
    public double getMrpValue() { return mrp() * units(); }               // what the stock sells for
    public double getUnitMargin() { return mrp() - paid(); }              // MRP minus purchase price
    public double getMarginValue() { return getUnitMargin() * units(); }  // margin if all of it is sold

    // Copies the fields the user can edit in the form
    public void copyFrom(Item o) {
        name = o.name; category = o.category; barcode = o.barcode; location = o.location;
        quantity = o.quantity; unit = o.unit; cost = o.cost; sellingPrice = o.sellingPrice; expiryDate = o.expiryDate;
    }

    public Long getId() { return id; }                 public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }         public void setUserId(Long userId) { this.userId = userId; }
    public String getName() { return name; }           public void setName(String name) { this.name = name; }
    public String getCategory() { return category; }   public void setCategory(String category) { this.category = category; }
    public String getBarcode() { return barcode; }     public void setBarcode(String barcode) { this.barcode = barcode; }
    public String getLocation() { return location; }   public void setLocation(String location) { this.location = location; }
    public Double getQuantity() { return quantity; }   public void setQuantity(Double quantity) { this.quantity = quantity; }
    public String getUnit() { return unit; }           public void setUnit(String unit) { this.unit = unit; }
    public Double getCost() { return cost; }           public void setCost(Double cost) { this.cost = cost; }
    public Double getSellingPrice() { return sellingPrice; } public void setSellingPrice(Double p) { this.sellingPrice = p; }
    public LocalDate getExpiryDate() { return expiryDate; } public void setExpiryDate(LocalDate d) { this.expiryDate = d; }
    public String getStatus() { return status; }       public void setStatus(String status) { this.status = status; }
    public LocalDate getClosedAt() { return closedAt; } public void setClosedAt(LocalDate closedAt) { this.closedAt = closedAt; }
    public String getSeenState() { return seenState; } public void setSeenState(String s) { this.seenState = s; }
    public Long getPhotoVersion() { return photoVersion; } public void setPhotoVersion(Long v) { this.photoVersion = v; }
    public int getAlertDays() { return alertDays; }      public void setAlertDays(int d) { this.alertDays = d > 0 ? d : 3; }
}
