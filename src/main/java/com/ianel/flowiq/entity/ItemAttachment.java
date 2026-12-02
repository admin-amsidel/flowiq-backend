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

/**
 * A file kept on a work item (or on one of its comments): proof, screenshots, architecture. The bytes are read only
 * by ItemAttachmentRepository.data(): lists use a projection without them.
 */
@Entity
@Table(name = "item_attachments")
@Getter
@Setter
@NoArgsConstructor
public class ItemAttachment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "comment_id")
    private Long commentId;

    @Column(nullable = false, length = 250)
    private String fileName;

    @Column(nullable = false, length = 150)
    private String contentType;

    @Column(nullable = false)
    private long sizeBytes;

    @Column(length = 300)
    private String description;

    @Column(nullable = false, columnDefinition = "bytea")
    private byte[] data;

    @Column(nullable = false, length = 40)
    private String uploadedBy;

    @Column(nullable = false, length = 120)
    private String uploadedByName;

    @Column(nullable = false)
    private LocalDateTime uploadedAt;

    @PrePersist
    void created() {
        uploadedAt = LocalDateTime.now();
    }
}
