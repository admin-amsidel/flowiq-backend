/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One change: a field of an item or document (old -> new), or a create / delete. Only ever added. */
@Entity
@Table(name = "change_history")
@Getter
@Setter
@NoArgsConstructor
public class ChangeEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String entityType;

    @Column(nullable = false)
    private Long entityId;

    @Column(length = 60)
    private String entityCode;

    @Column(nullable = false, length = 20)
    private String action;

    @Column(length = 60)
    private String fieldName;

    @Column(columnDefinition = "text")
    private String oldValue;

    @Column(columnDefinition = "text")
    private String newValue;

    @Column(nullable = false, length = 40)
    private String changedBy;

    @Column(nullable = false)
    private Instant changedAt;
}
