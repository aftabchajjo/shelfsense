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
        // After a correct login: remember who it is, then open the dashboard
        AuthenticationSuccessHandler onSuccess = (req, res, auth) -> {
            User u = users.findByEmail(auth.getName()).orElseThrow();
            HttpSession s = req.getSession();
            s.setAttribute("userId", u.getId());
            s.setAttribute("shopName", u.getShopName());
            s.setAttribute("alertDays", u.getAlertDays());
            res.sendRedirect(req.getContextPath() + "/dashboard");
        };
        // After a wrong login: keep the typed email, show one safe message
        AuthenticationFailureHandler onFailure = (req, res, ex) -> {
            HttpSession s = req.getSession();
            s.setAttribute("loginEmail", req.getParameter("email"));
            s.setAttribute("loginError", ex instanceof LockedException
                    ? "Too many wrong attempts. This account is locked for 15 minutes."
                    : "Incorrect email or password.");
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
