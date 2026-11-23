package com.expirytrack.config;

import com.expirytrack.model.User;
import com.expirytrack.repo.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, UserRepository users) throws Exception {
        // After a correct login: remember who it is, then open the dashboard
        AuthenticationSuccessHandler onSuccess = (req, res, auth) -> {
            User u = users.findByEmail(auth.getName()).orElseThrow();
            HttpSession s = req.getSession();
            s.setAttribute("userId", u.getId());
            s.setAttribute("shopName", u.getShopName());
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

        http
            .authorizeHttpRequests(a -> a
                .requestMatchers(antMatcher("/login"), antMatcher("/register"), antMatcher("/forgot"), antMatcher("/about"),
                        antMatcher("/reset"), antMatcher("/*.css"), antMatcher("/*.js"),
                        antMatcher("/h2-console/**"), antMatcher("/error")).permitAll()
                .anyRequest().authenticated())      // every other page needs a login
            .formLogin(f -> f.loginPage("/login").loginProcessingUrl("/login")
                    .usernameParameter("email").passwordParameter("password")
                    .successHandler(onSuccess).failureHandler(onFailure))
            .logout(l -> l.logoutUrl("/logout").logoutSuccessUrl("/login?logout"))
            .csrf(c -> c.ignoringRequestMatchers(antMatcher("/h2-console/**")))
            .headers(h -> h.frameOptions(f -> f.sameOrigin()));
        return http.build();
    }
}
