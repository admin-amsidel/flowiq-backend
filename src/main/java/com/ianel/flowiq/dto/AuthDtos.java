/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.dto;

import com.ianel.flowiq.entity.AppUser;
import com.ianel.flowiq.entity.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Sign-in, the signed-in person, users and menu access. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(@NotBlank(message = "Enter your user ID") String userId,
                               @NotBlank(message = "Enter your password") String password) {
    }

    public record LoginResponse(String token, String tokenType, Instant expiresAt, UserView user) {
    }

    public record ChangePasswordRequest(@NotBlank(message = "Enter your current password") String currentPassword,
                                        @NotBlank(message = "Enter a new password") String newPassword) {
    }

    /** brandId: a brand login's own brand; brandIds: the brands a Manager / Developer / Tester works on. */
    public record UserView(Long id, String userId, String name, String email, String phone, Role role, Long brandId,
                           String brandCode, String brandName, boolean active, boolean mustChangePassword, List<Long> brandIds) {

        public static UserView of(AppUser u) {
            return of(u, List.of());
        }

        public static UserView of(AppUser u, List<Long> brandIds) {
            return new UserView(u.getId(), u.getUserId(), u.getName(), u.getEmail(), u.getPhone(), u.getRole(),
                    u.getBrand() == null ? null : u.getBrand().getId(),
                    u.getBrand() == null ? null : u.getBrand().getCode(),
                    u.getBrand() == null ? null : u.getBrand().getName(), u.isActive(), u.isMustChangePassword(), brandIds);
        }
    }

    /**
     * New user (password required) or a change (password ignored; use reset). brandId: a brand login's brand;
     * brandIds: the brands a Manager / Developer / Tester works on.
     */
    public record UserRequest(@NotBlank(message = "Enter a user ID") @Size(max = 40) String userId,
                              @NotBlank(message = "Enter the name") @Size(max = 120) String name,
                              @Size(max = 150) String email,
                              @Size(max = 30) String phone,
                              @NotNull(message = "Choose a role") Role role,
                              Long brandId,
                              List<Long> brandIds,
                              Boolean active,
                              String password) {
    }

    public record ResetPasswordRequest(@NotBlank(message = "Enter a temporary password") String newPassword) {
    }

    /** A menu the person may open, with the sub-menus they may open. */
    public record MenuNode(String code, String name, String description, int checkpoint, String path, String icon,
                           List<MenuNode> children) {
    }

    /** all: every menu ("*"); codes: every menu code allowed; menus: the allowed tree, for the sidebar. */
    public record AccessView(boolean all, List<String> codes, List<MenuNode> menus) {
    }

    /** One user's or role's ticks, as stored. */
    public record AccessTicks(String subjectType, String subjectKey, List<String> checkpoints) {
    }
}
