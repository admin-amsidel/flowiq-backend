/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.repository;

import com.ianel.flowiq.entity.DocumentSection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface DocumentSectionRepository extends JpaRepository<DocumentSection, Long> {

    List<DocumentSection> findByDocumentIdOrderBySortOrderAscIdAsc(Long documentId);

    @Query("select coalesce(max(s.sortOrder), 0) from DocumentSection s where s.documentId = :documentId")
    int maxSortOrder(Long documentId);

    long countByDocumentId(Long documentId);
}
