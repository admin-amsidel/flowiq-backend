/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.controller;

import com.ianel.flowiq.dto.AuthDtos.AccessTicks;
import com.ianel.flowiq.dto.AuthDtos.ResetPasswordRequest;
import com.ianel.flowiq.dto.AuthDtos.UserRequest;
import com.ianel.flowiq.dto.AuthDtos.UserView;
import com.ianel.flowiq.dto.HistoryView;
import com.ianel.flowiq.entity.AccessSubject;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.ChangeEntryRepository;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.security.Checkpoint;
import com.ianel.flowiq.security.Menus;
import com.ianel.flowiq.service.MenuAccessService;
import com.ianel.flowiq.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Locale;

/** Users, menu access (both changed by admins only, see SecurityConfig) and the change history log. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AdminController {

    private final UserService users;
    private final MenuAccessService menuAccess;
    private final ChangeEntryRepository historyRows;

    @GetMapping("/users")
    @Checkpoint({Menus.USERS, Menus.MENU_ACCESS})
    public List<UserView> users() {
        return users.list();
    }

    @PostMapping("/users")
    @Checkpoint(Menus.USERS)
    public UserView createUser(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody UserRequest req) {
        return users.create(me, req);
    }

    @PutMapping("/users/{id}")
    @Checkpoint(Menus.USERS)
    public UserView updateUser(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @Valid @RequestBody UserRequest req) {
        return users.update(me, id, req);
    }

    @PostMapping("/users/{id}/reset-password")
    @Checkpoint(Menus.USERS)
    public void resetPassword(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @Valid @RequestBody ResetPasswordRequest req) {
        users.resetPassword(me, id, req.newPassword());
    }

    /** Every menu with its checkpoint, for the Menu access screen. */
    @GetMapping("/menu-access/menus")
    @Checkpoint(Menus.MENU_ACCESS)
    public List<Menus.Def> menus() {
        return Menus.ALL;
    }

    @GetMapping("/menu-access/{type}/{key}")
    @Checkpoint(Menus.MENU_ACCESS)
    public AccessTicks ticks(@PathVariable String type, @PathVariable String key) {
        AccessSubject t = subject(type);
        return new AccessTicks(t.name(), key, menuAccess.ticksOf(t, key));
    }

    @PutMapping("/menu-access/{type}/{key}")
    @Checkpoint(Menus.MENU_ACCESS)
    public AccessTicks setTicks(@PathVariable String type, @PathVariable String key, @RequestBody AccessTicks body) {
        AccessSubject t = subject(type);
        menuAccess.replace(t, key, body.checkpoints() == null ? List.of() : body.checkpoints());
        return new AccessTicks(t.name(), key, menuAccess.ticksOf(t, key));
    }

    /** The latest changes to everything (limit, at most 2000). */
    @GetMapping("/history")
    @Checkpoint(Menus.HISTORY_LOG)
    public List<HistoryView> history(@RequestParam(defaultValue = "500") int limit) {
        return historyRows.findAllByOrderByChangedAtDescIdDesc(PageRequest.of(0, Math.max(1, Math.min(limit, 2000))))
                .stream().map(HistoryView::of).toList();
    }

    private static AccessSubject subject(String type) {
        try {
            return AccessSubject.valueOf(type.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Type must be USER or ROLE");
        }
    }
}
