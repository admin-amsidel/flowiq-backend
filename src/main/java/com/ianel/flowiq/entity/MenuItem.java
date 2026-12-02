/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A menu or sub-menu with its checkpoint number, kept in step with security/Menus.java at every start. */
@Entity
@Table(name = "menus")
@Getter
@Setter
@NoArgsConstructor
public class MenuItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 400)
    private String description;

    @Column(nullable = false, unique = true)
    private int checkpoint;

    @Column(length = 40)
    private String parentCode;

    @Column(length = 120)
    private String path;

    @Column(length = 40)
    private String icon;

    @Column(nullable = false)
    private int sortOrder;
}
