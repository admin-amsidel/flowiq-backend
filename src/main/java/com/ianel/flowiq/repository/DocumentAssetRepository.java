/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.repository;

import com.ianel.flowiq.entity.DocumentAsset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;

public interface DocumentAssetRepository extends JpaRepository<DocumentAsset, Long> {

    /** An image's details without its bytes. */
    record AssetInfo(Long id, Long documentId, Long sectionId, String fileName, String contentType, long sizeBytes,
                     String caption, String createdBy, LocalDateTime createdAt) {
    }

    @Query("select new com.ianel.flowiq.repository.DocumentAssetRepository$AssetInfo(a.id, a.documentId, a.sectionId,"
            + " a.fileName, a.contentType, a.sizeBytes, a.caption, a.createdBy, a.createdAt)"
            + " from DocumentAsset a where a.documentId = :documentId order by a.id")
    List<AssetInfo> infoByDocument(Long documentId);

    @Query("select new com.ianel.flowiq.repository.DocumentAssetRepository$AssetInfo(a.id, a.documentId, a.sectionId,"
            + " a.fileName, a.contentType, a.sizeBytes, a.caption, a.createdBy, a.createdAt)"
            + " from DocumentAsset a where a.id = :id")
    java.util.Optional<AssetInfo> info(Long id);

    @Query("select a.data from DocumentAsset a where a.id = :id")
    byte[] data(Long id);

    long countByDocumentId(Long documentId);
}
