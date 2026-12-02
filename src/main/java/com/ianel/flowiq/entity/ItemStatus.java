/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

import java.util.EnumSet;
import java.util.Set;

/** Where a work item stands. CANCELLED, REJECTED and RESOLVED close it (it is then never overdue). */
public enum ItemStatus {
    DRAFT("Draft"),
    OPEN("Open"),
    ASSIGNED("Assigned"),
    IN_PROGRESS("In progress"),
    UNDER_ANALYSIS("Under analysis"),
    UNDER_DEVELOPMENT("Under development"),
    DEVELOPMENT_COMPLETED("Development completed"),
    CANCELLED("Cancelled"),
    REJECTED("Rejected"),
    ASSIGNED_TESTING("Assigned testing"),
    UNDER_TESTING("Under testing"),
    UNDER_BUG_FIX("Under bug fix"),
    APPROVED_FOR_RELEASE("Approved for release"),
    RESOLVED("Resolved");

    public static final Set<ItemStatus> CLOSED = EnumSet.of(CANCELLED, REJECTED, RESOLVED);
    /** What a brand login may choose when raising a request. */
    public static final Set<ItemStatus> BRAND_CHOICES = EnumSet.of(DRAFT, OPEN);

    private final String label;

    ItemStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean closed() {
        return CLOSED.contains(this);
    }

    /** Text from a PDF or a person ("Under Development", "under_development", "Inprogress") to a status; null when unknown. */
    public static ItemStatus parse(String s) {
        if (s == null || s.isBlank()) return null;
        String k = s.trim().toUpperCase().replaceAll("[^A-Z]+", "");
        for (ItemStatus st : values()) {
            if (st.name().replace("_", "").equals(k)) return st;
        }
        if (k.equals("UNDERDEVELOPEMENT")) return UNDER_DEVELOPMENT;
        if (k.equals("CACELLED") || k.equals("CANCELED")) return CANCELLED;
        return null;
    }
}
