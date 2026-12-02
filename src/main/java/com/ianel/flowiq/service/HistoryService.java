/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.entity.ChangeEntry;
import com.ianel.flowiq.repository.ChangeEntryRepository;
import com.ianel.flowiq.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Objects;

/**
 * Writes the change history in the same transaction as the change: one row per changed field (old -> new), or one row
 * for a create, delete or upload. Rows are only ever added.
 */
@Service
@RequiredArgsConstructor
public class HistoryService {

    public static final String ITEM = "ITEM";
    public static final String DOCUMENT = "DOCUMENT";
    public static final String BRAND = "BRAND";
    public static final String PRODUCT = "PRODUCT";
    public static final String USER = "USER";

    private static final int MAX = 20000;

    private final ChangeEntryRepository repository;

    public void record(AuthUser me, String entityType, Long entityId, String code, String action, String field,
                       String oldValue, String newValue) {
        ChangeEntry e = new ChangeEntry();
        e.setEntityType(entityType);
        e.setEntityId(entityId);
        e.setEntityCode(code);
        e.setAction(action);
        e.setFieldName(field);
        e.setOldValue(cut(oldValue));
        e.setNewValue(cut(newValue));
        e.setChangedBy(me == null ? "system" : me.userId());
        e.setChangedAt(Instant.now());
        repository.save(e);
    }

    /** Collects the fields that changed in one save, then writes one UPDATE row each. */
    public Changes changes(AuthUser me, String entityType, Long entityId, String code) {
        return new Changes(me, entityType, entityId, code);
    }

    private static String cut(String s) {
        return s != null && s.length() > MAX ? s.substring(0, MAX) + " ..." : s;
    }

    public final class Changes {
        private final AuthUser me;
        private final String entityType;
        private final Long entityId;
        private final String code;
        private int count;

        private Changes(AuthUser me, String entityType, Long entityId, String code) {
            this.me = me;
            this.entityType = entityType;
            this.entityId = entityId;
            this.code = code;
        }

        /** Records the field when its value changed (blank and null count as the same). */
        public Changes field(String name, Object before, Object after) {
            String b = text(before);
            String a = text(after);
            if (!Objects.equals(b, a)) {
                record(me, entityType, entityId, code, "UPDATE", name, b, a);
                count++;
            }
            return this;
        }

        public int count() {
            return count;
        }

        private static String text(Object v) {
            if (v == null) return null;
            String s = v instanceof java.math.BigDecimal d ? d.stripTrailingZeros().toPlainString() : v.toString();
            return s.isBlank() ? null : s;
        }
    }
}
