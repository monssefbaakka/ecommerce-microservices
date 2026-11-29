package com.monssef.authservice.user;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates a test account at startup, to try the shop without registering. Opt-in (app.demo-data).
 * Its password is public: it is always a USER, never an ADMIN.
 */
@Slf4j
@Component
public class DemoUserInitializer implements ApplicationRunner {

    static final String EMAIL = "demo@example.com";
    static final String PASSWORD = "demo-password";

    private final UserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final boolean enabled;

    public DemoUserInitializer(UserRepository repository, PasswordEncoder passwordEncoder,
                               @Value("${app.demo-data:false}") boolean enabled) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        // Also true after a restart: the account was created on a previous start
        if (!enabled || repository.existsByEmailIgnoreCase(EMAIL)) {
            return;
        }
        User user = new User();
        user.setEmail(EMAIL);
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setRole(Role.USER);
        repository.save(user);
        log.info("Demo account created: {}", EMAIL);
    }
}
