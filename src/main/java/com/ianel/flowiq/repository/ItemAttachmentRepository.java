/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.repository;

import com.ianel.flowiq.entity.ItemAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ItemAttachmentRepository extends JpaRepository<ItemAttachment, Long> {

    /** A file's details without its bytes. */
    record FileInfo(Long id, Long itemId, Long commentId, String fileName, String contentType, long sizeBytes,
                    String description, String uploadedBy, String uploadedByName, LocalDateTime uploadedAt) {
    }

    @Query("select new com.ianel.flowiq.repository.ItemAttachmentRepository$FileInfo(a.id, a.itemId, a.commentId, a.fileName,"
            + " a.contentType, a.sizeBytes, a.description, a.uploadedBy, a.uploadedByName, a.uploadedAt)"
            + " from ItemAttachment a where a.itemId = :itemId order by a.uploadedAt desc, a.id desc")
    List<FileInfo> infoByItem(Long itemId);

    @Query("select new com.ianel.flowiq.repository.ItemAttachmentRepository$FileInfo(a.id, a.itemId, a.commentId, a.fileName,"
            + " a.contentType, a.sizeBytes, a.description, a.uploadedBy, a.uploadedByName, a.uploadedAt)"
            + " from ItemAttachment a where a.id = :id")
    Optional<FileInfo> info(Long id);

    @Query("select a.data from ItemAttachment a where a.id = :id")
    byte[] data(Long id);

    long countByItemId(Long itemId);
}
