/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.repository;

import com.ianel.flowiq.entity.AccessSubject;
import com.ianel.flowiq.entity.MenuAccess;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface MenuAccessRepository extends JpaRepository<MenuAccess, Long> {

    @Modifying
    @Query("delete from MenuAccess a where a.subjectType = :type and a.subjectKey = :key")
    void deleteBySubject(AccessSubject type, String key);
}
