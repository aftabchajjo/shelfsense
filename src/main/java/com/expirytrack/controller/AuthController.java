package com.expirytrack.controller;

import com.expirytrack.config.AppUserDetailsService;
import com.expirytrack.config.DemoDataRunner;
import com.expirytrack.model.User;
import com.expirytrack.repo.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;

// Pages for register, login and "forgot password".
// The actual login check is done by Spring Security (see config/SecurityConfig).
@Controller
public class AuthController {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final DemoDataRunner demoRunner;
    private final AppUserDetailsService userDetailsService;

    public AuthController(UserRepository users, PasswordEncoder encoder,
                          DemoDataRunner demoRunner, AppUserDetailsService userDetailsService) {
        this.users = users;
        this.encoder = encoder;
        this.demoRunner = demoRunner;
        this.userDetailsService = userDetailsService;
    }

    private String passwordProblem(String p) {
        if (p.length() < 8) return "Password must be at least 8 characters.";
        if (!p.matches(".*[A-Za-z].*") || !p.matches(".*\\d.*"))
            return "Password must contain at least one letter and one number.";
        return null;
    }

    // Answers are compared in lower case, so "Tommy" and "tommy" both work
    private String normalize(String answer) { return answer.trim().toLowerCase(); }

    @GetMapping("/")
    public String home() { return "redirect:/dashboard"; }

    // ---------- register ----------
    @GetMapping("/register")
    public String registerForm(@RequestParam(required = false) String email, HttpSession session, Model model) {
        if (session.getAttribute("userId") != null) return "redirect:/dashboard";
        if (email != null && !email.isBlank()) model.addAttribute("email", email.trim().toLowerCase());
        model.addAttribute("questions", User.QUESTIONS);
        return "register";
    }

    @PostMapping("/register")
    public String register(@RequestParam String shopName, @RequestParam String email,
                           @RequestParam String password, @RequestParam String question,
                           @RequestParam String answer, Model model, RedirectAttributes ra) {
        email = email.trim().toLowerCase();
        String error = null;
        if (shopName.isBlank() || email.isBlank() || answer.isBlank()) error = "Please fill in all the fields.";
        else if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) error = "Please enter a valid email address.";
        else if (!User.QUESTIONS.contains(question)) error = "Please choose a security question.";
        else error = passwordProblem(password);
        if (error == null && users.existsByEmail(email)) error = "That email is already registered. Try logging in.";
        if (error != null) {
            model.addAttribute("error", error);
            model.addAttribute("questions", User.QUESTIONS);
            model.addAttribute("shopName", shopName);       // only the password box ends up empty
            model.addAttribute("email", email);
            model.addAttribute("answer", answer);
            model.addAttribute("selectedQuestion", question);
            return "register";
        }
        User u = new User(shopName.trim(), email, encoder.encode(password));
        u.setSecurityQuestion(question);
        u.setSecurityAnswerHash(encoder.encode(normalize(answer)));
        users.save(u);
        ra.addFlashAttribute("success", "Account created. Please log in.");
        return "redirect:/login";
    }

    // ---------- login page (the check itself is done by Spring Security) ----------
    @GetMapping("/login")
    public String loginForm(@RequestParam(required = false) String logout,
                            HttpSession session, Model model) {
        if (session.getAttribute("userId") != null) return "redirect:/dashboard";
        model.addAttribute("email", session.getAttribute("loginEmail"));
        model.addAttribute("error", session.getAttribute("loginError"));
        model.addAttribute("needsRegister", Boolean.TRUE.equals(session.getAttribute("loginNeedsRegister")));
        session.removeAttribute("loginEmail");
        session.removeAttribute("loginError");
        session.removeAttribute("loginNeedsRegister");
        if (logout != null) model.addAttribute("success", "You have been logged out.");
        return "login";
    }

    // One-click demo shop login so teachers, friends or new shopkeepers can explore immediately
    @PostMapping("/demo-login")
    public String demoLogin(HttpServletRequest req, HttpServletResponse res, RedirectAttributes ra) {
        User demo = demoRunner.ensureDemoUser();
        UserDetails details = userDetailsService.loadUserByUsername(demo.getEmail());
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                details, null, details.getAuthorities());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, req, res);

        HttpSession session = req.getSession(true);
        session.setAttribute("userId", demo.getId());
        session.setAttribute("shopName", demo.getShopName());
        session.setAttribute("alertDays", demo.getAlertDays());
        session.setAttribute("viewMode", demo.getViewMode());
        session.setAttribute("themeColor", demo.getThemeColor());
        ra.addFlashAttribute("success", "Welcome to GreenMart Demo! Explore inventory, barcode scan, alerts & analytics.");
        return "redirect:/dashboard";
    }

    // ---------- forgot password (security question) ----------
    // The question shown for an email that does not exist looks just like a real one,
    // so nobody can use this page to find out which emails are registered.
    private String questionFor(User u, String email) {
        if (u != null && u.getSecurityQuestion() != null) return u.getSecurityQuestion();
        return User.QUESTIONS.get(Math.floorMod(email.hashCode(), User.QUESTIONS.size()));
    }

    @GetMapping("/forgot")
    public String forgotForm(HttpSession session) {
        session.removeAttribute("resetEmail");
        return "forgot";
    }

    // Step 1: verify the account exists before showing its security question
    @PostMapping("/forgot")
    public String forgot(@RequestParam String email, HttpSession session, Model model) {
        email = email.trim().toLowerCase();
        User u = users.findByEmail(email).orElse(null);
        if (u == null) {
            session.removeAttribute("resetEmail");
            model.addAttribute("email", email);
            model.addAttribute("needsRegister", true);
            model.addAttribute("error", "We couldn't find an account for " + email + ". Please register a new shop account first.");
            return "forgot";
        }
        if (u.getSecurityQuestion() == null || u.getSecurityQuestion().isBlank()) {
            session.removeAttribute("resetEmail");
            model.addAttribute("email", email);
            model.addAttribute("error", "No recovery question was set on this account.");
            return "forgot";
        }
        session.setAttribute("resetEmail", email);
        model.addAttribute("question", u.getSecurityQuestion());
        return "forgot";
    }

    // Step 2: check the answer, then save the new password
    @PostMapping("/reset")
    public String reset(@RequestParam String answer, @RequestParam String newPassword,
                        HttpSession session, Model model, RedirectAttributes ra) {
        String email = (String) session.getAttribute("resetEmail");
        if (email == null) return "redirect:/forgot";
        User u = users.findByEmail(email).orElse(null);

        if (u != null && u.getLockedUntil() != null && u.getLockedUntil().isAfter(LocalDateTime.now())) {
            model.addAttribute("error", "Too many wrong attempts. Please try again in 15 minutes.");
            return "forgot";
        }
        boolean correct = u != null && u.getSecurityAnswerHash() != null
                && encoder.matches(normalize(answer), u.getSecurityAnswerHash());
        if (!correct) {
            if (u != null) {                               // 5 wrong answers lock the account for 15 minutes
                int n = (u.getFailedAttempts() == null ? 0 : u.getFailedAttempts()) + 1;
                if (n >= 5) {
                    u.setLockedUntil(LocalDateTime.now().plusMinutes(15));
                    n = 0;
                }
                u.setFailedAttempts(n);
                users.save(u);
            }
            model.addAttribute("question", questionFor(u, email));
            model.addAttribute("error", "That answer is not correct.");
            return "forgot";
        }
        String problem = passwordProblem(newPassword);
        if (problem != null) {
            model.addAttribute("question", questionFor(u, email));
            model.addAttribute("error", problem);
            return "forgot";
        }
        if (u == null) return "redirect:/forgot";
        u.setPasswordHash(encoder.encode(newPassword));
        u.setFailedAttempts(0);
        u.setLockedUntil(null);
        users.save(u);
        session.removeAttribute("resetEmail");
        ra.addFlashAttribute("success", "Password changed. Please log in.");
        return "redirect:/login";
    }
}
