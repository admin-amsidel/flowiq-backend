/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.security;

import com.ianel.flowiq.entity.ItemType;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * FLOWIQ's menus and sub-menus with their checkpoint numbers, kept in the menus table at start-up (MenuBootstrap).
 * A new page gets a line here, an Angular route, and a @Checkpoint on its API. The web app builds its sidebar and its
 * route guards from what /api/auth/access returns. Change password is always available and is not listed.
 */
public final class Menus {

    public static final String DASHBOARD = "DASHBOARD";
    public static final String WORK = "WORK";
    public static final String ITEMS_ALL = "ITEMS_ALL";
    public static final String FEATURES = "FEATURES";
    public static final String REQUIREMENTS = "REQUIREMENTS";
    public static final String BUGS = "BUGS";
    public static final String STORIES = "STORIES";
    public static final String RELEASES = "RELEASES";
    /** Not a page: change status beyond Draft/Open, assign, effort, branch details, analysis notes. Its own tick. */
    public static final String ITEM_EVALUATE = "ITEM_EVALUATE";
    public static final String DOCS = "DOCS";
    public static final String DOCUMENTS = "DOCUMENTS";
    public static final String REPORTS = "REPORTS";
    public static final String REPORT_OVERVIEW = "REPORT_OVERVIEW";
    public static final String ADMIN = "ADMIN";
    public static final String PRODUCTS = "PRODUCTS";
    public static final String BRANDS = "BRANDS";
    public static final String USERS = "USERS";
    public static final String MENU_ACCESS = "MENU_ACCESS";
    public static final String HISTORY_LOG = "HISTORY_LOG";

    /** Sub-menus that a tick on their parent does not give: each needs its own tick (or "*"). */
    public static final Set<String> OWN_TICK = Set.of(ITEM_EVALUATE);

    /** The menu that gives each item type (ITEMS_ALL gives every type). */
    public static final Map<ItemType, String> TYPE_MENU = Map.of(
            ItemType.FEATURE, FEATURES, ItemType.REQUIREMENT, REQUIREMENTS, ItemType.BUG, BUGS,
            ItemType.STORY, STORIES, ItemType.RELEASE, RELEASES);

    /** A menu: checkpoint number, parent, the web app's page (null = a group or a permission), icon. */
    public record Def(String code, String name, String description, int checkpoint, String parent, String path, String icon) {
    }

    public static final List<Def> ALL = List.of(
            new Def(DASHBOARD, "Dashboard", "Open, overdue and assigned work at a glance", 100, null, "/portal/dashboard", "pi-th-large"),

            new Def(WORK, "Work items", "Features, requirements, bugs, stories and release tracks", 1000, null, null, "pi-briefcase"),
            new Def(ITEMS_ALL, "All items", "Every work item of every type in one list", 1001, WORK, "/portal/items/ALL", "pi-list"),
            new Def(FEATURES, "Features", "FT: product features", 1002, WORK, "/portal/items/FEATURE", "pi-star"),
            new Def(REQUIREMENTS, "Requirements", "RQ: requirements and service requests from brands", 1003, WORK, "/portal/items/REQUIREMENT", "pi-file-edit"),
            new Def(BUGS, "Bugs", "BG: bugs reported by brands or found by the team", 1004, WORK, "/portal/items/BUG", "pi-exclamation-circle"),
            new Def(STORIES, "Stories", "ST: user stories", 1005, WORK, "/portal/items/STORY", "pi-bookmark"),
            new Def(RELEASES, "Release tracks", "CH: releases and what goes in them", 1006, WORK, "/portal/items/RELEASE", "pi-send"),
            new Def(ITEM_EVALUATE, "Evaluate & assign", "Change status, assign, set effort, branch details and analysis notes. Its own tick", 1010, WORK, null, "pi-check-square"),

            new Def(DOCS, "Documents", "Functionality documents", 2000, null, null, "pi-folder"),
            new Def(DOCUMENTS, "Functionality documents", "Documents with sections, images and diagrams; import from PDF", 2001, DOCS, "/portal/documents", "pi-file"),

            new Def(REPORTS, "Reports", "Category, status, effort, assignee and overdue reports", 3000, null, null, "pi-chart-bar"),
            new Def(REPORT_OVERVIEW, "Reports", "Category, status, effort, assignee and overdue reports", 3001, REPORTS, "/portal/reports", "pi-chart-pie"),

            new Def(ADMIN, "Administration", "Products, brands, users and who may open what", 9000, null, null, "pi-cog"),
            new Def(PRODUCTS, "Products", "IANEL products that items and documents belong to", 9001, ADMIN, "/portal/admin/products", "pi-box"),
            new Def(BRANDS, "Brands", "Customer brands that raise requests", 9002, ADMIN, "/portal/admin/brands", "pi-tags"),
            new Def(USERS, "Users", "Who signs in, their role and brand, password resets", 9003, ADMIN, "/portal/admin/users", "pi-users"),
            new Def(MENU_ACCESS, "Menu access", "Which menus each role or user may open", 9004, ADMIN, "/portal/admin/menu-access", "pi-shield"),
            new Def(HISTORY_LOG, "Change history", "Every change to items, documents and masters: who, when, what", 9005, ADMIN, "/portal/admin/history", "pi-history"));

    /** First start: what each role gets (by checkpoint; a parent gives its sub-menus). Admins always have "*". */
    public static final Map<String, List<String>> DEFAULT_ACCESS = Map.of(
            "MANAGER", List.of("100", "1000", "1010", "2000", "3000", "9001", "9002", "9005"),
            "DEVELOPER", List.of("100", "1000", "1010", "2000", "3000"),
            "TESTER", List.of("100", "1000", "1010", "2000", "3000"),
            "BRAND", List.of("100", "1003", "1004"));

    private Menus() {
    }
}
