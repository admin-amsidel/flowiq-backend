/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.entity.AccessSubject;
import com.ianel.flowiq.entity.MenuAccess;
import com.ianel.flowiq.entity.Role;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.MenuAccessRepository;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.security.Menus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Which menus each person may open (the checkpoints). A user with rows of their own gets only those; anyone else gets
 * their role's. A ticked menu gives its sub-menus, except those in Menus.OWN_TICK. Admins always have every menu. The
 * ticks are kept in memory and reloaded after every change made through the app.
 */
@Service
@RequiredArgsConstructor
public class MenuAccessService {

    private final MenuAccessRepository repository;

    private final Map<String, Set<String>> ticks = new ConcurrentHashMap<>();

    private static final Map<String, Menus.Def> BY_CODE = Menus.ALL.stream()
            .collect(Collectors.toMap(Menus.Def::code, d -> d, (a, b) -> a, LinkedHashMap::new));

    @Transactional(readOnly = true)
    public void reload() {
        Map<String, Set<String>> fresh = new HashMap<>();
        for (MenuAccess a : repository.findAll()) {
            fresh.computeIfAbsent(a.getSubjectType() + ":" + a.getSubjectKey(), k -> new LinkedHashSet<>()).add(a.getCheckpoint());
        }
        ticks.clear();
        ticks.putAll(fresh);
    }

    /** The codes of every menu this person may open. */
    public Set<String> allowedCodes(AuthUser me) {
        Set<String> given = givenCheckpoints(me);
        boolean all = given.contains(MenuAccess.ALL);
        Set<String> codes = new LinkedHashSet<>();
        for (Menus.Def d : Menus.ALL) {
            if (all || allowed(d, given)) {
                codes.add(d.code());
            }
        }
        return codes;
    }

    public boolean hasAll(AuthUser me) {
        return givenCheckpoints(me).contains(MenuAccess.ALL);
    }

    public boolean can(AuthUser me, String... codes) {
        Set<String> allowed = allowedCodes(me);
        for (String c : codes) {
            if (allowed.contains(c)) return true;
        }
        return false;
    }

    /** The checkpoints given to this user or role, as stored. */
    public List<String> ticksOf(AccessSubject type, String key) {
        return new ArrayList<>(ticks.getOrDefault(type + ":" + key, Set.of()));
    }

    /** Replaces the ticks of a user or role; an empty list for a user = back to their role's. */
    @Transactional
    public void replace(AccessSubject type, String key, List<String> checkpoints) {
        Set<String> known = Menus.ALL.stream().map(d -> String.valueOf(d.checkpoint())).collect(Collectors.toSet());
        for (String c : checkpoints) {
            if (!MenuAccess.ALL.equals(c) && !known.contains(c)) {
                throw ApiException.badRequest("Unknown checkpoint " + c);
            }
        }
        if (type == AccessSubject.ROLE && (Role.ADMIN.name().equals(key) || Role.OWNER.name().equals(key))) {
            throw ApiException.badRequest("Owners and admins always have every menu");
        }
        repository.deleteBySubject(type, key);
        repository.flush();
        new LinkedHashSet<>(checkpoints).forEach(c -> repository.save(new MenuAccess(type, key, c)));
        repository.flush();
        reload();
    }

    private Set<String> givenCheckpoints(AuthUser me) {
        if (me.isAdmin()) return Set.of(MenuAccess.ALL);
        Set<String> own = ticks.get(AccessSubject.USER + ":" + me.userId());
        if (own != null && !own.isEmpty()) return own;
        return ticks.getOrDefault(AccessSubject.ROLE + ":" + me.role().name(), Set.of());
    }

    /** Its own checkpoint is given, or (unless it needs its own tick) one of its parents'. */
    private static boolean allowed(Menus.Def d, Set<String> given) {
        if (given.contains(String.valueOf(d.checkpoint()))) return true;
        if (Menus.OWN_TICK.contains(d.code())) return false;
        Menus.Def parent = d.parent() == null ? null : BY_CODE.get(d.parent());
        while (parent != null) {
            if (given.contains(String.valueOf(parent.checkpoint()))) return true;
            parent = parent.parent() == null ? null : BY_CODE.get(parent.parent());
        }
        return false;
    }
}
