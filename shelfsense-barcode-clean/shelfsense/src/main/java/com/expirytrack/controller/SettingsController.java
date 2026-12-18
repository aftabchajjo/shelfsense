package com.expirytrack.controller;

import com.expirytrack.model.User;
import com.expirytrack.repo.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class SettingsController {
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
        return "settings";
    }

    @PostMapping("/settings/password")
    public String changePassword(@RequestParam String currentPassword, @RequestParam String newPassword,
                                 HttpSession session, RedirectAttributes ra) {
        User u = current(session);
        if (u == null) return "redirect:/login";
        if (!encoder.matches(currentPassword, u.getPasswordHash())) {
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
        if (!encoder.matches(currentPassword, u.getPasswordHash())) {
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
