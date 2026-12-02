/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.repository;

import com.ianel.flowiq.entity.ItemType;
import com.ianel.flowiq.entity.WorkItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface WorkItemRepository extends JpaRepository<WorkItem, Long>, JpaSpecificationExecutor<WorkItem> {

    /** A feature to link items and documents to. */
    record FeatureRef(Long id, String code, String header, Long productId, Long brandId) {
    }

    @EntityGraph(attributePaths = {"product", "brand", "feature", "assignedTo", "createdBy"})
    Optional<WorkItem> findWithAllById(Long id);

    Optional<WorkItem> findByCodeIgnoreCase(String code);

    @Query("select new com.ianel.flowiq.repository.WorkItemRepository$FeatureRef(w.id, w.code, w.header, p.id, b.id)"
            + " from WorkItem w left join w.product p left join w.brand b where w.itemType = :type order by w.itemNo desc")
    List<FeatureRef> refsOfType(ItemType type);
}
