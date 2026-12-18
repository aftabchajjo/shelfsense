package com.expirytrack.config;

import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;
import com.expirytrack.repo.UserRepository;

import java.time.LocalDateTime;

// Counts wrong passwords. After 5 in a row the account is locked for 15 minutes.
@Component
public class LoginAttemptListener {
    private static final int MAX_ATTEMPTS = 5;
    private final UserRepository users;

    public LoginAttemptListener(UserRepository users) { this.users = users; }

    @EventListener
    public void onWrongPassword(AuthenticationFailureBadCredentialsEvent e) {
        users.findByEmail(e.getAuthentication().getName().trim().toLowerCase()).ifPresent(u -> {
            int n = (u.getFailedAttempts() == null ? 0 : u.getFailedAttempts()) + 1;
            if (n >= MAX_ATTEMPTS) {
                u.setLockedUntil(LocalDateTime.now().plusMinutes(15));
                n = 0;
            }
            u.setFailedAttempts(n);
            users.save(u);
        });
    }

    @EventListener
    public void onSuccess(AuthenticationSuccessEvent e) {
        users.findByEmail(e.getAuthentication().getName()).ifPresent(u -> {
            u.setFailedAttempts(0);
            u.setLockedUntil(null);
            users.save(u);
        });
    }
}
