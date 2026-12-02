/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One tick: this user or role may use this checkpoint (and the menus below it); "*" = every menu. */
@Entity
@Table(name = "menu_access")
@Getter
@Setter
@NoArgsConstructor
public class MenuAccess {

    public static final String ALL = "*";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AccessSubject subjectType;

    @Column(nullable = false, length = 40)
    private String subjectKey;

    @Column(nullable = false, length = 10)
    private String checkpoint;

    public MenuAccess(AccessSubject subjectType, String subjectKey, String checkpoint) {
        this.subjectType = subjectType;
        this.subjectKey = subjectKey;
        this.checkpoint = checkpoint;
    }
}
