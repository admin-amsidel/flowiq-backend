/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.config;

import com.ianel.flowiq.entity.AppUser;
import com.ianel.flowiq.entity.Role;
import com.ianel.flowiq.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** First start on an empty schema: one owner (ADMIN_USER_ID / ADMIN_PASSWORD) who must choose a new password at first sign-in. */
@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class DataBootstrap implements ApplicationRunner {

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transactions;

    @Value("${app.bootstrap.admin.user-id}")
    private String adminUserId;
    @Value("${app.bootstrap.admin.password}")
    private String adminPassword;
    @Value("${app.bootstrap.admin.name}")
    private String adminName;

    @Override
    public void run(ApplicationArguments args) {
        transactions.executeWithoutResult(status -> {
            if (users.count() == 0) {
                AppUser admin = new AppUser();
                admin.setUserId(adminUserId);
                admin.setName(adminName);
                admin.setRole(Role.OWNER);
                admin.setPasswordHash(encoder.encode(adminPassword));
                admin.setMustChangePassword(true);
                users.save(admin);
                log.info("First owner created: user ID '{}' (must choose a new password at first sign-in)", adminUserId);
            }
        });
    }
}
