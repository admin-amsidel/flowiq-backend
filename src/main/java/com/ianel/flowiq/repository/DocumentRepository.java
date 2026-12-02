/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.repository;

import com.ianel.flowiq.entity.Document;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    @EntityGraph(attributePaths = {"product", "brand", "workItem"})
    List<Document> findAllByOrderByUpdatedAtDescCreatedAtDesc();

    @EntityGraph(attributePaths = {"product", "brand", "workItem"})
    Optional<Document> findWithAllById(Long id);
}
