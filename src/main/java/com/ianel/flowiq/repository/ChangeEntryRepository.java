/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.repository;

import com.ianel.flowiq.entity.ChangeEntry;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChangeEntryRepository extends JpaRepository<ChangeEntry, Long> {

    List<ChangeEntry> findByEntityTypeAndEntityIdOrderByChangedAtDescIdDesc(String entityType, Long entityId);

    List<ChangeEntry> findAllByOrderByChangedAtDescIdDesc(Pageable page);
}
