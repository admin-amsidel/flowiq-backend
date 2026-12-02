/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.dto;

import com.ianel.flowiq.entity.ChangeEntry;

import java.time.Instant;

/** One row of an item's or document's history, or of the change history log. */
public record HistoryView(Long id, String entityType, Long entityId, String entityCode, String action, String field,
                          String oldValue, String newValue, String changedBy, Instant changedAt) {

    public static HistoryView of(ChangeEntry e) {
        return new HistoryView(e.getId(), e.getEntityType(), e.getEntityId(), e.getEntityCode(), e.getAction(),
                e.getFieldName(), e.getOldValue(), e.getNewValue(), e.getChangedBy(), e.getChangedAt());
    }
}
