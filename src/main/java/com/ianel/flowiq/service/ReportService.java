/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.ItemDtos.ItemFilter;
import com.ianel.flowiq.dto.ItemDtos.ItemRow;
import com.ianel.flowiq.dto.ReportDtos.Bucket;
import com.ianel.flowiq.dto.ReportDtos.Dashboard;
import com.ianel.flowiq.dto.ReportDtos.MonthPoint;
import com.ianel.flowiq.dto.ReportDtos.OverdueRow;
import com.ianel.flowiq.dto.ReportDtos.Summary;
import com.ianel.flowiq.dto.ReportDtos.Totals;
import com.ianel.flowiq.entity.WorkItem;
import com.ianel.flowiq.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Reports over the items the person may see (a brand login: its own brand's only): counts and effort by type, status,
 * product, brand, assignee and priority; what is past its expected end date and not done; what is due within a week;
 * and how many items came in and were closed each month.
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private final ItemService itemService;

    @Transactional(readOnly = true)
    public Summary summary(AuthUser me, ItemFilter filter) {
        List<WorkItem> items = itemService.find(me, filter);
        LocalDate today = LocalDate.now();
        List<OverdueRow> overdue = overdue(items, today);
        List<ItemRow> dueSoon = items.stream()
                .filter(w -> !w.getStatus().closed() && w.getExpectedEndDate() != null
                        && !w.getExpectedEndDate().isBefore(today) && !w.getExpectedEndDate().isAfter(today.plusDays(7)))
                .sorted(Comparator.comparing(WorkItem::getExpectedEndDate))
                .map(w -> ItemRow.of(w, today)).toList();
        return new Summary(totals(items, today),
                buckets(items, today, w -> w.getItemType().name(), w -> w.getItemType().label(), true),
                buckets(items, today, w -> w.getStatus().name(), w -> w.getStatus().label(), true),
                buckets(items, today, w -> w.getProduct() == null ? "-" : String.valueOf(w.getProduct().getId()),
                        w -> w.getProduct() == null ? "No product" : w.getProduct().getName(), false),
                buckets(items, today, w -> w.getBrand() == null ? "-" : String.valueOf(w.getBrand().getId()),
                        w -> w.getBrand() == null ? "Internal (no brand)" : w.getBrand().getName(), false),
                buckets(items, today, w -> w.getAssignedTo() == null ? "-" : String.valueOf(w.getAssignedTo().getId()),
                        w -> w.getAssignedTo() == null ? "Unassigned" : w.getAssignedTo().getName(), false),
                buckets(items, today, w -> w.getPriority().name(), w -> w.getPriority().name(), true),
                overdue, dueSoon, trend(items, today));
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(AuthUser me) {
        List<WorkItem> items = itemService.find(me, ItemFilter.none());
        LocalDate today = LocalDate.now();
        List<ItemRow> mine = items.stream()
                .filter(w -> !w.getStatus().closed() && (me.isBrand()
                        ? w.getCreatedBy().getId().equals(me.id())
                        : w.getAssignedTo() != null && w.getAssignedTo().getId().equals(me.id())))
                .sorted(Comparator.comparing(WorkItem::getExpectedEndDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(15).map(w -> ItemRow.of(w, today)).toList();
        List<ItemRow> recent = items.stream()
                .sorted(Comparator.comparing((WorkItem w) -> w.getUpdatedAt() == null ? w.getCreatedAt() : w.getUpdatedAt()).reversed())
                .limit(10).map(w -> ItemRow.of(w, today)).toList();
        List<OverdueRow> overdue = overdue(items, today);
        return new Dashboard(totals(items, today),
                buckets(items, today, w -> w.getItemType().name(), w -> w.getItemType().label(), true),
                buckets(items, today, w -> w.getStatus().name(), w -> w.getStatus().label(), true),
                mine, recent, overdue.subList(0, Math.min(10, overdue.size())));
    }

    private static List<OverdueRow> overdue(List<WorkItem> items, LocalDate today) {
        return items.stream().filter(w -> w.overdue(today))
                .sorted(Comparator.comparing(WorkItem::getExpectedEndDate))
                .map(w -> new OverdueRow(ItemRow.of(w, today), ChronoUnit.DAYS.between(w.getExpectedEndDate(), today)))
                .toList();
    }

    private static Totals totals(List<WorkItem> items, LocalDate today) {
        long open = items.stream().filter(w -> !w.getStatus().closed()).count();
        long overdue = items.stream().filter(w -> w.overdue(today)).count();
        long dueWeek = items.stream().filter(w -> !w.getStatus().closed() && w.getExpectedEndDate() != null
                && !w.getExpectedEndDate().isBefore(today) && !w.getExpectedEndDate().isAfter(today.plusDays(7))).count();
        long unassigned = items.stream().filter(w -> !w.getStatus().closed() && w.getAssignedTo() == null).count();
        return new Totals(items.size(), open, items.size() - open, overdue, dueWeek, unassigned,
                effort(items, w -> true), effort(items, w -> !w.getStatus().closed()), effort(items, w -> w.overdue(today)));
    }

    /** Buckets in enum order (ordered = true, by key's first appearance in the enum) or biggest first. */
    private static List<Bucket> buckets(List<WorkItem> items, LocalDate today, Function<WorkItem, String> key,
                                        Function<WorkItem, String> label, boolean enumOrder) {
        Map<String, List<WorkItem>> groups = new LinkedHashMap<>();
        Map<String, String> labels = new LinkedHashMap<>();
        List<WorkItem> sorted = new ArrayList<>(items);
        if (enumOrder) sorted.sort(Comparator.comparing(key));
        for (WorkItem w : sorted) {
            groups.computeIfAbsent(key.apply(w), k -> new ArrayList<>()).add(w);
            labels.putIfAbsent(key.apply(w), label.apply(w));
        }
        List<Bucket> out = new ArrayList<>();
        groups.forEach((k, list) -> {
            long open = list.stream().filter(w -> !w.getStatus().closed()).count();
            out.add(new Bucket(k, labels.get(k), list.size(), open, list.size() - open,
                    list.stream().filter(w -> w.overdue(today)).count(),
                    effort(list, w -> true), effort(list, w -> !w.getStatus().closed())));
        });
        if (enumOrder && !out.isEmpty()) {
            WorkItem any = items.get(0);
            out.sort(Comparator.comparingInt(b -> ordinal(b.key(), any)));
        } else {
            out.sort(Comparator.comparingLong(Bucket::total).reversed().thenComparing(Bucket::label));
        }
        return out;
    }

    /** Keeps type / status / priority buckets in the order the app lists them. */
    private static int ordinal(String key, WorkItem sample) {
        for (Class<? extends Enum<?>> e : List.<Class<? extends Enum<?>>>of(
                com.ianel.flowiq.entity.ItemType.class, com.ianel.flowiq.entity.ItemStatus.class, com.ianel.flowiq.entity.Priority.class)) {
            for (Enum<?> c : e.getEnumConstants()) {
                if (c.name().equals(key)) return c.ordinal();
            }
        }
        return Integer.MAX_VALUE;
    }

    private static BigDecimal effort(List<WorkItem> items, java.util.function.Predicate<WorkItem> which) {
        return items.stream().filter(which).map(WorkItem::getExpectedEffortPd).filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The last six months: items created and items closed in each. */
    private static List<MonthPoint> trend(List<WorkItem> items, LocalDate today) {
        List<MonthPoint> out = new ArrayList<>();
        YearMonth now = YearMonth.from(today);
        for (int i = 5; i >= 0; i--) {
            YearMonth m = now.minusMonths(i);
            long created = items.stream().filter(w -> YearMonth.from(w.getCreatedAt()).equals(m)).count();
            long closed = items.stream().filter(w -> w.getClosedAt() != null && YearMonth.from(w.getClosedAt()).equals(m)).count();
            out.add(new MonthPoint(m.toString(), created, closed));
        }
        return out;
    }
}
