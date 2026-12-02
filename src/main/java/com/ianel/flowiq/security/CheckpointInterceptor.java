/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.security;

import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.service.MenuAccessService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Refuses (403) an API marked with {@link Checkpoint} when the signed-in person has none of its menus, so a menu
 * hidden in the web app cannot be used by calling the API directly.
 */
@Component
@RequiredArgsConstructor
public class CheckpointInterceptor implements HandlerInterceptor {

    private final MenuAccessService menuAccess;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        Checkpoint checkpoint = method.getMethodAnnotation(Checkpoint.class);
        if (checkpoint == null) {
            checkpoint = method.getBeanType().getAnnotation(Checkpoint.class);
        }
        if (checkpoint == null) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthUser me) || !menuAccess.can(me, checkpoint.value())) {
            throw ApiException.forbidden("You do not have access to this menu. Ask your admin.");
        }
        return true;
    }
}
