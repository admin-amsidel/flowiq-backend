/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** An update on a work item, with its date and author; one made with a status change keeps the change. */
@Entity
@Table(name = "item_comments")
@Getter
@Setter
@NoArgsConstructor
public class ItemComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(nullable = false, columnDefinition = "text")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private ItemStatus statusFrom;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private ItemStatus statusTo;

    @Column(nullable = false, length = 40)
    private String createdBy;

    @Column(nullable = false, length = 120)
    private String createdByName;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void created() {
        createdAt = LocalDateTime.now();
    }
}
