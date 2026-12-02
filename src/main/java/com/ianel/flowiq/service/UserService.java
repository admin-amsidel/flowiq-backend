/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.AuthDtos.UserRequest;
import com.ianel.flowiq.dto.AuthDtos.UserView;
import com.ianel.flowiq.entity.AppUser;
import com.ianel.flowiq.entity.Brand;
import com.ianel.flowiq.entity.Role;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.AppUserRepository;
import com.ianel.flowiq.repository.BrandRepository;
import com.ianel.flowiq.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Users: owners and admins (everything), the IANEL team (Manager, Developer, Tester: each with the brands they work
 * on) and brand logins (exactly one brand). Changed by owners and admins only (SecurityConfig); only an owner makes or
 * changes owners, except that an admin may make the first one.
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final AppUserRepository users;
    private final BrandRepository brands;
    private final PasswordEncoder encoder;
    private final HistoryService history;
    private final MappingService mapping;

    @Transactional(readOnly = true)
    public List<UserView> list() {
        Map<Long, List<Long>> byUser = mapping.brandsByUser();
        return users.findAllByOrderByNameAsc().stream().map(u -> UserView.of(u, byUser.getOrDefault(u.getId(), List.of()))).toList();
    }

    @Transactional
    public UserView create(AuthUser me, UserRequest req) {
        if (users.existsByUserIdIgnoreCase(req.userId().trim())) {
            throw ApiException.conflict("User ID " + req.userId().trim() + " is already taken");
        }
        checkOwnerRule(me, null, req.role());
        AuthService.checkPasswordPolicy(req.password());
        AppUser u = new AppUser();
        u.setUserId(req.userId().trim());
        apply(u, req);
        u.setPasswordHash(encoder.encode(req.password()));
        u.setMustChangePassword(true);
        users.save(u);
        List<Long> brandIds = saveBrands(u, req);
        history.record(me, HistoryService.USER, u.getId(), u.getUserId(), "CREATE", null, null, describe(u, brandIds));
        return UserView.of(u, brandIds);
    }

    @Transactional
    public UserView update(AuthUser me, Long id, UserRequest req) {
        AppUser u = users.findWithBrandById(id).orElseThrow(() -> ApiException.notFound("User"));
        boolean self = u.getId().equals(me.id());
        if (self && (req.role() != u.getRole() || Boolean.FALSE.equals(req.active()))) {
            throw ApiException.badRequest("You cannot change your own role or switch off your own account");
        }
        checkOwnerRule(me, u.getRole(), req.role());
        String before = describe(u, mapping.brandsOf(u.getId()));
        boolean wasActive = u.isActive();
        apply(u, req);
        if (wasActive && !u.isActive()) {
            u.setPasswordChangedAt(Instant.now());
        }
        List<Long> brandIds = saveBrands(u, req);
        history.changes(me, HistoryService.USER, u.getId(), u.getUserId()).field("user", before, describe(u, brandIds));
        return UserView.of(u, brandIds);
    }

    @Transactional
    public void resetPassword(AuthUser me, Long id, String password) {
        AppUser u = users.findWithBrandById(id).orElseThrow(() -> ApiException.notFound("User"));
        if (u.getId().equals(me.id())) {
            throw ApiException.badRequest("Change your own password under Change password");
        }
        checkOwnerRule(me, u.getRole(), u.getRole());
        AuthService.checkPasswordPolicy(password);
        u.setPasswordHash(encoder.encode(password));
        u.setMustChangePassword(true);
        u.setFailedAttempts(0);
        u.setLockedUntil(null);
        u.setPasswordChangedAt(Instant.now());
        history.record(me, HistoryService.USER, u.getId(), u.getUserId(), "RESET_PASSWORD", null, null, null);
    }

    /** Only an owner makes, changes or resets owners; while there is no owner at all, an admin may make the first. */
    private void checkOwnerRule(AuthUser me, Role current, Role wanted) {
        boolean touchesOwner = current == Role.OWNER || wanted == Role.OWNER;
        if (!touchesOwner || me.role() == Role.OWNER) return;
        boolean firstOwner = current == null || current != Role.OWNER;
        if (firstOwner && me.isAdmin() && users.findAllByOrderByNameAsc().stream().noneMatch(x -> x.getRole() == Role.OWNER)) return;
        throw ApiException.forbidden("Only an owner can make or change owners");
    }

    private void apply(AppUser u, UserRequest req) {
        Brand brand = null;
        if (req.role() == Role.BRAND) {
            if (req.brandId() == null) throw ApiException.badRequest("Choose the brand this login belongs to");
            brand = brands.findById(req.brandId()).orElseThrow(() -> ApiException.notFound("Brand"));
        }
        u.setName(req.name().trim());
        u.setEmail(blank(req.email()));
        u.setPhone(blank(req.phone()));
        u.setRole(req.role());
        u.setBrand(brand);
        u.setActive(req.active() == null || req.active());
    }

    /** The brands a Manager / Developer / Tester works on; nobody else has any. */
    private List<Long> saveBrands(AppUser u, UserRequest req) {
        List<Long> ids = u.getRole().mappedToBrands() && req.brandIds() != null ? req.brandIds().stream().distinct().toList() : List.of();
        for (Long b : ids) {
            if (!brands.existsById(b)) throw ApiException.notFound("Brand " + b);
        }
        mapping.setBrands(u.getId(), ids);
        return ids;
    }

    private String describe(AppUser u, List<Long> brandIds) {
        String brandCodes = brandIds.isEmpty() ? "" : ", brands " + brands.findAllById(brandIds).stream()
                .map(Brand::getCode).sorted().collect(Collectors.joining(" "));
        return u.getName() + " (" + u.getRole() + (u.getBrand() == null ? "" : ", " + u.getBrand().getCode()) + brandCodes
                + (u.isActive() ? "" : ", disabled") + ")";
    }

    static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
