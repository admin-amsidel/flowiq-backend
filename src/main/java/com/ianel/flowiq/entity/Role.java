/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

/**
 * OWNER and ADMIN: everything, and the only roles that may delete (only an owner makes owners). MANAGER / DEVELOPER / TESTER: the IANEL team. BRAND: a
 * customer brand's login, sees and raises only its own brand's requests.
 */
public enum Role {
    OWNER, ADMIN, MANAGER, DEVELOPER, TESTER, BRAND;

    public boolean internal() {
        return this != BRAND;
    }

    /** Owners and admins: every menu, may delete, can be assigned any brand's items. */
    public boolean admin() {
        return this == OWNER || this == ADMIN;
    }

    /** The IANEL team members whose brands are set under Users (an item of a brand goes only to its people). */
    public boolean mappedToBrands() {
        return this == MANAGER || this == DEVELOPER || this == TESTER;
    }
}
