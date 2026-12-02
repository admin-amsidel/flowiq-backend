/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** A feature, requirement, bug, release track or story, with its code (FT1, BG7...) given at creation. */
@Entity
@Table(name = "work_items")
@Getter
@Setter
@NoArgsConstructor
public class WorkItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false, length = 20)
    private ItemType itemType;

    @Column(nullable = false)
    private int itemNo;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(nullable = false, length = 250)
    private String header;

    @Column(columnDefinition = "text")
    private String overview;

    @Column(columnDefinition = "text")
    private String description;

    @Column(columnDefinition = "text")
    private String impactedAreas;

    @Column(columnDefinition = "text")
    private String testCases;

    @Column(columnDefinition = "text")
    private String branchDetails;

    /** The IANEL team's evaluation of the request. */
    @Column(columnDefinition = "text")
    private String analysisNotes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "brand_id")
    private Brand brand;

    /** The feature this item belongs to (any type may point at a FEATURE). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "feature_id")
    private WorkItem feature;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ItemStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Priority priority = Priority.MEDIUM;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_to_id")
    private AppUser assignedTo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by_id", nullable = false)
    private AppUser createdBy;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(length = 40)
    private String updatedBy;

    private LocalDateTime updatedAt;

    private LocalDate expectedStartDate;

    private LocalDate expectedEndDate;

    @Column(name = "expected_effort_pd", precision = 8, scale = 2)
    private BigDecimal expectedEffortPd;

    private LocalDateTime closedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Source source = Source.MANUAL;

    @Version
    private long version;

    @PrePersist
    void created() {
        createdAt = LocalDateTime.now();
    }

    /** Past its expected end date and not closed. */
    public boolean overdue(LocalDate today) {
        return expectedEndDate != null && expectedEndDate.isBefore(today) && !status.closed();
    }
}
