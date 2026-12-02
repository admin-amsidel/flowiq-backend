/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

/** The kinds of work item and the prefix of their codes: FT1, RQ1, BG1, CH1, ST1. */
public enum ItemType {
    FEATURE("FT", "Feature"),
    REQUIREMENT("RQ", "Requirement"),
    BUG("BG", "Bug"),
    RELEASE("CH", "Release track"),
    STORY("ST", "Story");

    private final String prefix;
    private final String label;

    ItemType(String prefix, String label) {
        this.prefix = prefix;
        this.label = label;
    }

    public String prefix() {
        return prefix;
    }

    public String label() {
        return label;
    }
}
