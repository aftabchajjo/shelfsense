package com.expirytrack.config;

import com.expirytrack.model.User;
import com.expirytrack.repo.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.LocalDateTime;

import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           UserRepository users,
                                           AppUserDetailsService userDetailsService,
                                           @Value("${REMEMBER_ME_KEY:shelfsense-remember-me-key-2026}") String rememberKey) throws Exception {
        // After a correct login: reset any failed-attempt counter, remember who it is, then open the dashboard
        AuthenticationSuccessHandler onSuccess = (req, res, auth) -> {
            User u = users.findByEmail(auth.getName()).orElseThrow();
            if ((u.getFailedAttempts() != null && u.getFailedAttempts() > 0) || u.getLockedUntil() != null) {
                u.setFailedAttempts(0);
                u.setLockedUntil(null);
                users.save(u);
            }
            HttpSession s = req.getSession();
            s.setAttribute("userId", u.getId());
            s.setAttribute("shopName", u.getShopName());
            s.setAttribute("alertDays", u.getAlertDays());
            s.setAttribute("viewMode", u.getViewMode());
            s.setAttribute("themeColor", u.getThemeColor());
            res.sendRedirect(req.getContextPath() + "/dashboard");
        };
        // Smart login failure handling: distinguishes unregistered email vs wrong password + brute-force lockout
        AuthenticationFailureHandler onFailure = (req, res, ex) -> {
            HttpSession s = req.getSession();
            String rawEmail = req.getParameter("email");
            String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase();
            s.setAttribute("loginEmail", rawEmail);
            if (ex instanceof LockedException) {
                s.setAttribute("loginError", "Too many wrong attempts. This account is locked for 15 minutes.");
            } else {
                User u = email.isEmpty() ? null : users.findByEmail(email).orElse(null);
                if (u == null) {
                    s.setAttribute("loginError", "No account found for this email. Create an account below to get started.");
                    s.setAttribute("loginNeedsRegister", true);
                } else {
                    int n = (u.getFailedAttempts() == null ? 0 : u.getFailedAttempts()) + 1;
                    if (n >= 5) {
                        u.setLockedUntil(LocalDateTime.now().plusMinutes(15));
                        u.setFailedAttempts(0);
                        users.save(u);
                        s.setAttribute("loginError", "Too many wrong passwords. Account locked for 15 minutes.");
                    } else {
                        u.setFailedAttempts(n);
                        users.save(u);
                        int left = 5 - n;
                        s.setAttribute("loginError", "Wrong password. Please enter the right password ("
                                + left + (left == 1 ? " attempt left)." : " attempts left)."));
                    }
                }
            }
            res.sendRedirect(req.getContextPath() + "/login");
        };

        // Restores session attributes (userId, shopName, alertDays) when a user returns via "Remember me"
        OncePerRequestFilter sessionSyncFilter = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                    throws ServletException, IOException {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
                    HttpSession s = req.getSession(true);
                    if (s.getAttribute("userId") == null) {
                        users.findByEmail(auth.getName()).ifPresent(u -> {
                            s.setAttribute("userId", u.getId());
                            s.setAttribute("shopName", u.getShopName());
                            s.setAttribute("alertDays", u.getAlertDays());
                            s.setAttribute("viewMode", u.getViewMode());
                            s.setAttribute("themeColor", u.getThemeColor());
                        });
                    }
                }
                chain.doFilter(req, res);
            }
        };

        http
            .authorizeHttpRequests(a -> a
                .requestMatchers(antMatcher("/login"), antMatcher("/register"), antMatcher("/forgot"), antMatcher("/about"),
                        antMatcher("/reset"), antMatcher("/demo-login"), antMatcher("/health"),
                        antMatcher("/manifest.json"), antMatcher("/sw.js"), antMatcher("/icon.svg"),
                        antMatcher("/*.css"), antMatcher("/*.js"),
                        antMatcher("/h2-console/**"), antMatcher("/error")).permitAll()
                .anyRequest().authenticated())      // every other page needs a login
            .formLogin(f -> f.loginPage("/login").loginProcessingUrl("/login")
                    .usernameParameter("email").passwordParameter("password")
                    .successHandler(onSuccess).failureHandler(onFailure))
            .rememberMe(r -> r.key(rememberKey)
                    .rememberMeParameter("remember-me")
                    .tokenValiditySeconds(30 * 24 * 3600)
                    .userDetailsService(userDetailsService))
            .logout(l -> l.logoutUrl("/logout")
                    .deleteCookies("JSESSIONID", "remember-me")
                    .logoutSuccessUrl("/login?logout"))
            .addFilterAfter(sessionSyncFilter, AnonymousAuthenticationFilter.class)
            .csrf(c -> c.ignoringRequestMatchers(antMatcher("/h2-console/**")))
            .headers(h -> h.frameOptions(f -> f.sameOrigin()));
        return http.build();
    }
}
