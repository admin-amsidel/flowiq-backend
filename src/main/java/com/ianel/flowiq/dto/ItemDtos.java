/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.dto;

import com.ianel.flowiq.entity.ItemStatus;
import com.ianel.flowiq.entity.ItemType;
import com.ianel.flowiq.entity.Priority;
import com.ianel.flowiq.entity.Source;
import com.ianel.flowiq.entity.WorkItem;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Work items: the form, the full view, the list row, the list filter and a draft read from a PDF. */
public final class ItemDtos {

    private ItemDtos() {
    }

    /**
     * New item (type required) or a change (type ignored: an item keeps its code). version: the one opened, for clashes.
     * comment: an update saved with the change; required when the item is closed (Resolved / Cancelled / Rejected).
     */
    public record ItemRequest(ItemType type,
                              @Size(max = 250, message = "The header can have up to 250 characters") String header,
                              String overview,
                              String description,
                              String impactedAreas,
                              String testCases,
                              String branchDetails,
                              String analysisNotes,
                              Long productId,
                              Long brandId,
                              Long featureId,
                              ItemStatus status,
                              Priority priority,
                              Long assignedToId,
                              LocalDate expectedStartDate,
                              LocalDate expectedEndDate,
                              @DecimalMin(value = "0", message = "Effort cannot be negative")
                              @DecimalMax(value = "999999", message = "Effort is too large") BigDecimal expectedEffortPd,
                              Source source,
                              Long version,
                              @Size(max = 20000, message = "The comment is too long") String comment) {
    }

    public record ItemView(Long id, ItemType type, String typeLabel, String code, String header, String overview,
                           String description, String impactedAreas, String testCases, String branchDetails,
                           String analysisNotes, Long productId, String productName, Long brandId, String brandName,
                           Long featureId, String featureCode, String featureHeader, ItemStatus status, String statusLabel,
                           Priority priority, Long assignedToId, String assignedToName, Long createdById, String createdByName,
                           LocalDateTime createdAt, String updatedBy, LocalDateTime updatedAt, LocalDate expectedStartDate,
                           LocalDate expectedEndDate, BigDecimal expectedEffortPd, LocalDateTime closedAt, Source source,
                           boolean overdue, long version, boolean canEdit, boolean canEvaluate, boolean canDelete,
                           long commentCount, long attachmentCount) {
    }

    public record ItemRow(Long id, ItemType type, String code, String header, Long productId, String productName,
                          Long brandId, String brandName, String featureCode, ItemStatus status, String statusLabel,
                          Priority priority, Long assignedToId, String assignedToName, String createdByName,
                          LocalDateTime createdAt, LocalDateTime updatedAt, LocalDate expectedStartDate,
                          LocalDate expectedEndDate, BigDecimal expectedEffortPd, boolean overdue, Source source) {

        public static ItemRow of(WorkItem w, LocalDate today) {
            return new ItemRow(w.getId(), w.getItemType(), w.getCode(), w.getHeader(),
                    w.getProduct() == null ? null : w.getProduct().getId(),
                    w.getProduct() == null ? null : w.getProduct().getName(),
                    w.getBrand() == null ? null : w.getBrand().getId(),
                    w.getBrand() == null ? null : w.getBrand().getName(),
                    w.getFeature() == null ? null : w.getFeature().getCode(),
                    w.getStatus(), w.getStatus().label(), w.getPriority(),
                    w.getAssignedTo() == null ? null : w.getAssignedTo().getId(),
                    w.getAssignedTo() == null ? null : w.getAssignedTo().getName(),
                    w.getCreatedBy().getName(), w.getCreatedAt(), w.getUpdatedAt(), w.getExpectedStartDate(),
                    w.getExpectedEndDate(), w.getExpectedEffortPd(), w.overdue(today), w.getSource());
        }
    }

    /**
     * List and report filters, all optional. statuses: any of them; open: not Cancelled / Rejected / Resolved;
     * overdue: open and past the expected end date; from / to: created between (inclusive).
     */
    public record ItemFilter(ItemType type, Long productId, Long brandId, List<ItemStatus> statuses, Long assignedToId,
                             Boolean unassigned, Long featureId, Long createdById, Boolean open, Boolean overdue,
                             String q, LocalDate from, LocalDate to) {

        public static ItemFilter none() {
            return new ItemFilter(null, null, null, null, null, null, null, null, null, null, null, null, null);
        }
    }

    /**
     * What was read from a PDF, for the person to check and save. notes: what could not be matched, and what was added;
     * extraSections: the headings outside the format that were added to the description; images: the pictures of the
     * PDF (screenshots, diagrams), attached to the item as files when it is saved.
     */
    public record ItemDraft(ItemRequest draft, List<String> notes, int labelledFields, String text,
                            List<String> extraSections, List<DraftImage> images) {
    }

    /** A picture from an item PDF, as base64 PNG. */
    public record DraftImage(String fileName, String contentType, String base64, String caption) {
    }
}
