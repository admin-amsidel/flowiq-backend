/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.security;

import com.ianel.flowiq.entity.AppUser;
import com.ianel.flowiq.entity.Role;

/**
 * The signed-in person, in controllers as {@code @AuthenticationPrincipal AuthUser me}. Built from the database on
 * every request, so a role or brand change applies at once. brandId is set only for BRAND logins.
 */
public record AuthUser(Long id, String userId, String name, Role role, Long brandId) {

    public static AuthUser of(AppUser u) {
        return new AuthUser(u.getId(), u.getUserId(), u.getName(), u.getRole(), u.getBrand() == null ? null : u.getBrand().getId());
    }

    public boolean isAdmin() {
        return role == Role.ADMIN || role == Role.OWNER;
    }

    /** A customer brand's login: sees and raises only its own brand's items. */
    public boolean isBrand() {
        return role == Role.BRAND;
    }
}
