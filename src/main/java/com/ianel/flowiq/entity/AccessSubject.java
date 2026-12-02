/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

/** Whose menu access a row is: one user (key = user id) or a role (key = ADMIN, MANAGER...). */
public enum AccessSubject {
    USER, ROLE
}
