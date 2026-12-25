package com.expirytrack.controller;

import com.expirytrack.config.DemoDataRunner;
import com.expirytrack.model.User;
import com.expirytrack.repo.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
public class SettingsController {
    private static final List<Integer> ALERT_OPTIONS = List.of(3, 5, 7, 14, 30);
    private static final Map<String, String> THEME_OPTIONS = new LinkedHashMap<>();
    static {
        THEME_OPTIONS.put("emerald", "Emerald Green & White (Default)");
        THEME_OPTIONS.put("purple", "Royal Purple & White");
        THEME_OPTIONS.put("blue", "Ocean Blue & White");
        THEME_OPTIONS.put("amber", "Warm Amber & White");
        THEME_OPTIONS.put("slate", "Classic Slate & White");
    }

    private final UserRepository users;
    private final PasswordEncoder encoder;

    public SettingsController(UserRepository users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    private User current(HttpSession s) {
        Long id = (Long) s.getAttribute("userId");
        return id == null ? null : users.findById(id).orElse(null);
    }

    @GetMapping("/settings")
    public String page(HttpSession session, Model model) {
        User u = current(session);
        if (u == null) return "redirect:/login";
        model.addAttribute("user", u);
        model.addAttribute("questions", User.QUESTIONS);
        model.addAttribute("alertOptions", ALERT_OPTIONS);
        model.addAttribute("themeOptions", THEME_OPTIONS);
        return "settings";
    }

    @PostMapping("/settings/alerts")
    public String saveAlerts(@RequestParam int alertDays, HttpSession session, RedirectAttributes ra) {
        User u = current(session);
        if (u == null) return "redirect:/login";
        if (!ALERT_OPTIONS.contains(alertDays)) {
            ra.addFlashAttribute("error", "Please choose a valid warning window.");
            return "redirect:/settings";
        }
        u.setAlertDays(alertDays);
        users.save(u);
        session.setAttribute("alertDays", u.getAlertDays());
        ra.addFlashAttribute("success", "Expiry warning window updated to " + alertDays + " days.");
        return "redirect:/settings";
    }

    @PostMapping("/settings/view-mode")
    public String saveViewMode(@RequestParam String viewMode, HttpSession session, RedirectAttributes ra) {
        User u = current(session);
        if (u == null) return "redirect:/login";
        u.setViewMode(viewMode);
        users.save(u);
        session.setAttribute("viewMode", u.getViewMode());
        ra.addFlashAttribute("success", "Default inventory view set to "
                + ("quick".equals(u.getViewMode()) ? "Quick View" : "Detailed View") + ".");
        return "redirect:/settings";
    }

    @PostMapping("/settings/theme")
    public String saveTheme(@RequestParam String themeColor, HttpSession session, RedirectAttributes ra) {
        User u = current(session);
        if (u == null) return "redirect:/login";
        u.setThemeColor(themeColor);
        users.save(u);
        session.setAttribute("themeColor", u.getThemeColor());
        ra.addFlashAttribute("success", "Theme updated to " + THEME_OPTIONS.getOrDefault(u.getThemeColor(), "Emerald") + ".");
        return "redirect:/settings";
    }

    @PostMapping("/settings/password")
    public String changePassword(@RequestParam String currentPassword, @RequestParam String newPassword,
                                 HttpSession session, RedirectAttributes ra) {
        User u = current(session);
        if (u == null) return "redirect:/login";
        if (DemoDataRunner.DEMO_EMAIL.equals(u.getEmail())) {
            ra.addFlashAttribute("error", "The demo shop password cannot be changed.");
        } else if (!encoder.matches(currentPassword, u.getPasswordHash())) {
            ra.addFlashAttribute("error", "Your current password is not correct.");
        } else if (newPassword.length() < 8 || !newPassword.matches(".*[A-Za-z].*") || !newPassword.matches(".*\\d.*")) {
            ra.addFlashAttribute("error", "New password must be at least 8 characters with a letter and a number.");
        } else {
            u.setPasswordHash(encoder.encode(newPassword));
            users.save(u);
            ra.addFlashAttribute("success", "Password updated.");
        }
        return "redirect:/settings";
    }

    // Set or change the security question used by "Forgot password"
    @PostMapping("/settings/recovery")
    public String saveRecovery(@RequestParam String currentPassword, @RequestParam String question,
                               @RequestParam String answer, HttpSession session, RedirectAttributes ra) {
        User u = current(session);
        if (u == null) return "redirect:/login";
        if (DemoDataRunner.DEMO_EMAIL.equals(u.getEmail())) {
            ra.addFlashAttribute("error", "The demo shop recovery question cannot be changed.");
        } else if (!encoder.matches(currentPassword, u.getPasswordHash())) {
            ra.addFlashAttribute("error", "Your current password is not correct.");
        } else if (answer.isBlank() || !User.QUESTIONS.contains(question)) {
            ra.addFlashAttribute("error", "Choose a question and type an answer.");
        } else {
            u.setSecurityQuestion(question);
            u.setSecurityAnswerHash(encoder.encode(answer.trim().toLowerCase()));
            users.save(u);
            ra.addFlashAttribute("success", "Recovery question saved.");
        }
        return "redirect:/settings";
    }
}
