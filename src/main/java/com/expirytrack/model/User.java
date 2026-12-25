package com.expirytrack.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "users")
public class User {
    public static final List<String> QUESTIONS = List.of(
            "What was the name of your first pet?",
            "What is the name of your childhood best friend?",
            "In which city were you born?",
            "What was the name of your first school?");

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String shopName;
    @Column(unique = true)
    private String email;
    private String passwordHash;
    private String securityQuestion;
    private String securityAnswerHash;       // the answer is stored scrambled, like a password
    private Integer failedAttempts = 0;      // wrong passwords / answers in a row
    private LocalDateTime lockedUntil;       // set after too many wrong tries
    private Integer alertDays = 3;           // how many days before expiry to warn
    private String viewMode = "detailed";    // "detailed" or "quick" inventory layout
    private String themeColor = "emerald";   // emerald, purple, blue, amber, slate

    public User() {}
    public User(String shopName, String email, String passwordHash) {
        this.shopName = shopName;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public Long getId() { return id; }
    public String getShopName() { return shopName; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String h) { this.passwordHash = h; }
    public String getSecurityQuestion() { return securityQuestion; }
    public void setSecurityQuestion(String q) { this.securityQuestion = q; }
    public String getSecurityAnswerHash() { return securityAnswerHash; }
    public void setSecurityAnswerHash(String h) { this.securityAnswerHash = h; }
    public Integer getFailedAttempts() { return failedAttempts; }
    public void setFailedAttempts(Integer n) { this.failedAttempts = n; }
    public LocalDateTime getLockedUntil() { return lockedUntil; }
    public void setLockedUntil(LocalDateTime t) { this.lockedUntil = t; }
    public int getAlertDays() { return alertDays == null || alertDays < 1 ? 3 : alertDays; }
    public void setAlertDays(Integer d) { this.alertDays = (d == null || d < 1) ? 3 : d; }
    public String getViewMode() { return "quick".equals(viewMode) ? "quick" : "detailed"; }
    public void setViewMode(String m) { this.viewMode = "quick".equals(m) ? "quick" : "detailed"; }
   public String getThemeColor() {
        return themeColor != null && List.of("emerald", "purple", "blue", "amber", "slate").contains(themeColor) ? themeColor : "emerald";
    }
    public void setThemeColor(String c) {
        this.themeColor = c != null && List.of("emerald", "purple", "blue", "amber", "slate").contains(c) ? c : "emerald";
    }
}
