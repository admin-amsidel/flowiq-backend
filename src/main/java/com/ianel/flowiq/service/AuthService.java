/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.AuthDtos.AccessView;
import com.ianel.flowiq.dto.AuthDtos.LoginResponse;
import com.ianel.flowiq.dto.AuthDtos.MenuNode;
import com.ianel.flowiq.dto.AuthDtos.UserView;
import com.ianel.flowiq.entity.AppUser;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.AppUserRepository;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.security.Menus;
import com.ianel.flowiq.security.TokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Sign-in with lockout, the signed-in person, password changes and the menus they may open. */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final MenuAccessService menuAccess;

    @Value("${app.login.max-failed-attempts:5}")
    private int maxFailed;

    @Value("${app.login.lock-minutes:15}")
    private long lockMinutes;

    /** At least 8 characters with a letter, a number and a special character, and no spaces. */
    public static void checkPasswordPolicy(String pw) {
        if (pw == null || pw.length() < 8 || pw.length() > 72 || pw.chars().anyMatch(Character::isWhitespace)
                || pw.chars().noneMatch(Character::isLetter)
                || pw.chars().noneMatch(Character::isDigit)
                || pw.chars().allMatch(Character::isLetterOrDigit)) {
            throw ApiException.badRequest("The password needs at least 8 characters with a letter, a number and a special character, and no spaces");
        }
    }

    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(String userId, String password) {
        AppUser user = users.findByUserIdIgnoreCase(userId.trim())
                .orElseThrow(() -> ApiException.unauthorized("User ID or password is wrong"));
        if (!user.isActive()) {
            throw ApiException.unauthorized("This account is disabled. Please contact your admin.");
        }
        Instant now = Instant.now();
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw ApiException.unauthorized("Too many wrong passwords. Try again after "
                    + Math.max(1, Duration.between(now, user.getLockedUntil()).toMinutes()) + " minutes, or ask your admin to reset it.");
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            user.setFailedAttempts(user.getFailedAttempts() + 1);
            if (user.getFailedAttempts() >= maxFailed) {
                user.setLockedUntil(now.plus(Duration.ofMinutes(lockMinutes)));
                user.setFailedAttempts(0);
            }
            throw ApiException.unauthorized("User ID or password is wrong");
        }
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        TokenService.IssuedToken issued = tokens.issue(user);
        return new LoginResponse(issued.token(), "asd", issued.expiresAt(), UserView.of(user));
    }

    @Transactional(readOnly = true)
    public UserView me(AuthUser me) {
        return UserView.of(users.findWithBrandById(me.id()).orElseThrow(() -> ApiException.notFound("User")));
    }

    @Transactional
    public LoginResponse changePassword(AuthUser me, String current, String fresh) {
        AppUser user = users.findWithBrandById(me.id()).orElseThrow(() -> ApiException.notFound("User"));
        if (!encoder.matches(current, user.getPasswordHash())) {
            throw ApiException.badRequest("The current password is wrong");
        }
        if (current.equals(fresh)) {
            throw ApiException.badRequest("Choose a password different from the current one");
        }
        checkPasswordPolicy(fresh);
        user.setPasswordHash(encoder.encode(fresh));
        user.setMustChangePassword(false);
        // older tokens stop working; the new one below is issued after this moment
        user.setPasswordChangedAt(Instant.now().minusSeconds(1));
        TokenService.IssuedToken issued = tokens.issue(user);
        return new LoginResponse(issued.token(), "asd", issued.expiresAt(), UserView.of(user));
    }

    /** The menus this person may open, as a tree (sidebar) and as codes (route guards, buttons). */
    public AccessView access(AuthUser me) {
        Set<String> codes = menuAccess.allowedCodes(me);
        if (codes.isEmpty()) {
            throw ApiException.forbidden("No permission granted yet. Ask your admin to give you menus under Menu access.");
        }
        return new AccessView(menuAccess.hasAll(me), new ArrayList<>(codes), children(null, codes));
    }

    private static List<MenuNode> children(String parent, Set<String> codes) {
        List<MenuNode> nodes = new ArrayList<>();
        for (Menus.Def d : Menus.ALL) {
            boolean sameParent = parent == null ? d.parent() == null : parent.equals(d.parent());
            if (!sameParent) continue;
            List<MenuNode> kids = children(d.code(), codes);
            if (codes.contains(d.code()) || !kids.isEmpty()) {
                nodes.add(new MenuNode(d.code(), d.name(), d.description(), d.checkpoint(), d.path(), d.icon(), kids));
            }
        }
        return nodes;
    }
}
