/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.controller;

import com.ianel.flowiq.dto.AuthDtos.AccessView;
import com.ianel.flowiq.dto.AuthDtos.ChangePasswordRequest;
import com.ianel.flowiq.dto.AuthDtos.LoginRequest;
import com.ianel.flowiq.dto.AuthDtos.LoginResponse;
import com.ianel.flowiq.dto.AuthDtos.UserView;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        return auth.login(req.userId(), req.password());
    }

    @GetMapping("/me")
    public UserView me(@AuthenticationPrincipal AuthUser me) {
        return auth.me(me);
    }

    @PostMapping("/change-password")
    public LoginResponse changePassword(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ChangePasswordRequest req) {
        return auth.changePassword(me, req.currentPassword(), req.newPassword());
    }

    @GetMapping("/access")
    public AccessView access(@AuthenticationPrincipal AuthUser me) {
        return auth.access(me);
    }
}
