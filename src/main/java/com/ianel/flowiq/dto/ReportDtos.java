/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.dto;

import com.ianel.flowiq.dto.ItemDtos.ItemRow;

import java.math.BigDecimal;
import java.util.List;

/** Report figures: totals, the same counts split by type / status / product / brand / assignee / priority, and lists. */
public final class ReportDtos {

    private ReportDtos() {
    }

    public record Totals(long total, long open, long closed, long overdue, long dueThisWeek, long unassignedOpen,
                         BigDecimal effortPd, BigDecimal openEffortPd, BigDecimal overdueEffortPd) {
    }

    public record Bucket(String key, String label, long total, long open, long closed, long overdue,
                         BigDecimal effortPd, BigDecimal openEffortPd) {
    }

    public record OverdueRow(ItemRow item, long daysOverdue) {
    }

    public record MonthPoint(String month, long created, long closed) {
    }

    public record Summary(Totals totals, List<Bucket> byType, List<Bucket> byStatus, List<Bucket> byProduct,
                          List<Bucket> byBrand, List<Bucket> byAssignee, List<Bucket> byPriority,
                          List<OverdueRow> overdue, List<ItemRow> dueSoon, List<MonthPoint> trend) {
    }

    public record Dashboard(Totals totals, List<Bucket> byType, List<Bucket> byStatus, List<ItemRow> mine,
                            List<ItemRow> recent, List<OverdueRow> overdue) {
    }
}
