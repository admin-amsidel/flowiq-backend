/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.security;

import com.ianel.flowiq.entity.AppUser;
import com.ianel.flowiq.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Turns a valid token into the signed-in {@link AuthUser}, from the database on every call: a disabled account or a
 * changed password ends older sessions at once. Until a temporary password is replaced the person has no role, which
 * only lets them reach /api/auth/**.
 */
@Component
@RequiredArgsConstructor
public class UserTokenConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final AppUserRepository users;

    @Override
    @Transactional(readOnly = true)
    public AbstractAuthenticationToken convert(Jwt jwt) {
        AppUser user = users.findWithBrandById(Long.valueOf(jwt.getSubject()))
                .filter(AppUser::isActive)
                .orElseThrow(() -> new InvalidBearerTokenException("This account is disabled. Please contact your admin."));
        Instant changed = user.getPasswordChangedAt();
        if (changed != null && jwt.getIssuedAt() != null && jwt.getIssuedAt().isBefore(changed.truncatedTo(ChronoUnit.SECONDS))) {
            throw new InvalidBearerTokenException("Your password was changed. Please sign in again.");
        }
        List<GrantedAuthority> authorities = user.isMustChangePassword()
                ? List.of()
                : List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
        return UsernamePasswordAuthenticationToken.authenticated(AuthUser.of(user), jwt, authorities);
    }
}
