/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.HistoryView;
import com.ianel.flowiq.dto.ItemDtos.ItemFilter;
import com.ianel.flowiq.dto.ItemDtos.ItemRequest;
import com.ianel.flowiq.dto.ItemDtos.ItemRow;
import com.ianel.flowiq.dto.ItemDtos.ItemView;
import com.ianel.flowiq.entity.AppUser;
import com.ianel.flowiq.entity.ItemComment;
import com.ianel.flowiq.entity.ItemStatus;
import com.ianel.flowiq.entity.ItemType;
import com.ianel.flowiq.entity.Priority;
import com.ianel.flowiq.entity.Source;
import com.ianel.flowiq.entity.WorkItem;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.AppUserRepository;
import com.ianel.flowiq.repository.BrandRepository;
import com.ianel.flowiq.repository.ChangeEntryRepository;
import com.ianel.flowiq.repository.ItemAttachmentRepository;
import com.ianel.flowiq.repository.ItemCommentRepository;
import com.ianel.flowiq.repository.ProductRepository;
import com.ianel.flowiq.repository.WorkItemRepository;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.security.Menus;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Work items: features (FT), requirements (RQ), bugs (BG), release tracks (CH) and stories (ST).
 * <ul>
 *   <li>The code is given at creation from item_counters (FT1, FT2...), never typed and never changed.</li>
 *   <li>Each type needs its menu (or All items); a BRAND login only ever sees and raises its own brand's items.</li>
 *   <li>Status beyond Draft/Open, the assignee, dates, effort, branch details and analysis notes need the
 *       "Evaluate &amp; assign" tick. Without it, an item can be changed only while it is Draft or Open.</li>
 *   <li>Every change is written to the history, one row per field; only admins delete.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ItemService {

    private static final Set<ItemStatus> REQUESTER_EDITABLE = EnumSet.of(ItemStatus.DRAFT, ItemStatus.OPEN);

    private final WorkItemRepository items;
    private final ProductRepository products;
    private final BrandRepository brands;
    private final AppUserRepository users;
    private final ChangeEntryRepository historyRows;
    private final ItemCommentRepository commentRows;
    private final ItemAttachmentRepository fileRows;
    private final MenuAccessService menuAccess;
    private final HistoryService history;
    private final MappingService mapping;
    private final JdbcTemplate jdbc;

    // ------------------------------------------------------------------ who may do what
    public Set<ItemType> allowedTypes(AuthUser me) {
        return Arrays.stream(ItemType.values())
                .filter(t -> menuAccess.can(me, Menus.TYPE_MENU.get(t), Menus.ITEMS_ALL))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(ItemType.class)));
    }

    public boolean canEvaluate(AuthUser me) {
        return !me.isBrand() && menuAccess.can(me, Menus.ITEM_EVALUATE);
    }

    private void checkType(AuthUser me, ItemType t) {
        if (!allowedTypes(me).contains(t)) {
            throw ApiException.forbidden("You do not have access to " + t.label().toLowerCase() + "s. Ask your admin.");
        }
    }

    private boolean canEdit(AuthUser me, WorkItem w) {
        return canEvaluate(me) || REQUESTER_EDITABLE.contains(w.getStatus());
    }

    // ------------------------------------------------------------------ reading
    @Transactional(readOnly = true)
    public List<ItemRow> list(AuthUser me, ItemFilter f) {
        LocalDate today = LocalDate.now();
        return find(me, f).stream().map(w -> ItemRow.of(w, today)).toList();
    }

    /** The items this person may see that match the filter, newest first, with their product, brand and people. */
    @Transactional(readOnly = true)
    public List<WorkItem> find(AuthUser me, ItemFilter f) {
        return items.findAll(spec(me, f == null ? ItemFilter.none() : f),
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
    }

    @Transactional(readOnly = true)
    public ItemView get(AuthUser me, Long id) {
        return view(me, load(me, id));
    }

    @Transactional(readOnly = true)
    public ItemView getByCode(AuthUser me, String code) {
        WorkItem w = items.findByCodeIgnoreCase(code.trim()).orElseThrow(() -> ApiException.notFound("Item " + code));
        return view(me, load(me, w.getId()));
    }

    @Transactional(readOnly = true)
    public List<HistoryView> history(AuthUser me, Long id) {
        load(me, id);
        return historyRows.findByEntityTypeAndEntityIdOrderByChangedAtDescIdDesc(HistoryService.ITEM, id).stream()
                .map(HistoryView::of).toList();
    }

    // ------------------------------------------------------------------ changing
    @Transactional
    public ItemView create(AuthUser me, ItemRequest r) {
        if (r.type() == null) throw ApiException.badRequest("Choose the item type");
        checkType(me, r.type());
        boolean evaluator = canEvaluate(me);
        WorkItem w = new WorkItem();
        w.setItemType(r.type());
        int no = nextNumber(r.type());
        w.setItemNo(no);
        w.setCode(r.type().prefix() + no);
        w.setCreatedBy(users.findById(me.id()).orElseThrow(() -> ApiException.notFound("User")));
        w.setSource(r.source() == null ? Source.MANUAL : r.source());
        w.setStatus(ItemStatus.OPEN);
        applyContent(me, w, r);
        checkProductOfBrand(w);
        ItemStatus status = r.status() == null ? ItemStatus.OPEN : r.status();
        if (!evaluator && !REQUESTER_EDITABLE.contains(status)) {
            throw ApiException.forbidden("You can save it as Draft or Open; the IANEL team sets the status after evaluating it");
        }
        w.setStatus(status);
        if (evaluator) {
            applyEvaluation(w, r);
            checkAssigneeOfBrand(w);
            if (w.getAssignedTo() != null && REQUESTER_EDITABLE.contains(w.getStatus()) && r.status() == null) {
                w.setStatus(ItemStatus.ASSIGNED);
            }
        }
        w.setClosedAt(w.getStatus().closed() ? LocalDateTime.now() : null);
        String comment = UserService.blank(r.comment());
        requireClosingComment(w, comment);
        items.save(w);
        history.record(me, HistoryService.ITEM, w.getId(), w.getCode(), "CREATE", null, null,
                w.getHeader() + " [" + w.getStatus().label() + (w.getSource() == Source.PDF ? ", from PDF" : "") + "]");
        if (comment != null) writeComment(me, w, comment, null, w.getStatus());
        return view(me, w);
    }

    @Transactional
    public ItemView update(AuthUser me, Long id, ItemRequest r) {
        WorkItem w = load(me, id);
        if (r.version() != null && r.version() != w.getVersion()) {
            throw ApiException.conflict("Someone else changed " + w.getCode() + " meanwhile. Open it again and repeat your change.");
        }
        boolean evaluator = canEvaluate(me);
        if (!canEdit(me, w)) {
            throw ApiException.forbidden(w.getCode() + " is " + w.getStatus().label()
                    + ": once the team has picked it up, only the team can change it");
        }
        Map<String, Object> before = snapshot(w);
        ItemStatus oldStatus = w.getStatus();
        Long oldAssignee = w.getAssignedTo() == null ? null : w.getAssignedTo().getId();
        Long oldBrand = w.getBrand() == null ? null : w.getBrand().getId();
        Long oldProduct = w.getProduct() == null ? null : w.getProduct().getId();
        applyContent(me, w, r);
        boolean brandChanged = !Objects.equals(oldBrand, w.getBrand() == null ? null : w.getBrand().getId());
        // checked only when changed, so items saved before a brand's products were set can still be edited
        if (brandChanged || !Objects.equals(oldProduct, w.getProduct() == null ? null : w.getProduct().getId())) {
            checkProductOfBrand(w);
        }
        if (evaluator) {
            applyEvaluation(w, r);
            if (brandChanged || !Objects.equals(oldAssignee, w.getAssignedTo() == null ? null : w.getAssignedTo().getId())) {
                checkAssigneeOfBrand(w);
            }
            if (r.status() == null) w.setStatus(oldStatus);
            boolean newlyAssigned = w.getAssignedTo() != null && !w.getAssignedTo().getId().equals(oldAssignee);
            if (newlyAssigned && REQUESTER_EDITABLE.contains(w.getStatus()) && w.getStatus() == oldStatus) {
                w.setStatus(ItemStatus.ASSIGNED);
            }
        } else if (r.status() != null) {
            if (!REQUESTER_EDITABLE.contains(r.status())) {
                throw ApiException.forbidden("You can only switch between Draft and Open; the IANEL team sets the rest");
            }
            w.setStatus(r.status());
        }
        if (w.getStatus().closed() && !oldStatus.closed()) w.setClosedAt(LocalDateTime.now());
        if (!w.getStatus().closed()) w.setClosedAt(null);

        boolean statusChanged = w.getStatus() != oldStatus;
        String comment = UserService.blank(r.comment());
        if (statusChanged) requireClosingComment(w, comment);

        Map<String, Object> after = snapshot(w);
        HistoryService.Changes changes = history.changes(me, HistoryService.ITEM, w.getId(), w.getCode());
        before.forEach((field, old) -> changes.field(field, old, after.get(field)));
        if (changes.count() > 0) {
            w.setUpdatedAt(LocalDateTime.now());
            w.setUpdatedBy(me.userId());
        }
        items.saveAndFlush(w);
        // an update given with the save; with a status change it records the change too
        if (comment != null) writeComment(me, w, comment, statusChanged ? oldStatus : null, statusChanged ? w.getStatus() : null);
        return view(me, w);
    }

    /** Closing (Resolved / Cancelled / Rejected) needs a comment saying why. */
    private static void requireClosingComment(WorkItem w, String comment) {
        if (w.getStatus().closed() && comment == null) {
            throw ApiException.badRequest("Add a comment to mark " + (w.getCode() == null ? "the item" : w.getCode()) + " as "
                    + w.getStatus().label() + ": closing an item needs a comment saying why");
        }
    }

    /** Saves a comment on the item and records it in the history, with its date. */
    ItemComment writeComment(AuthUser me, WorkItem w, String body, ItemStatus from, ItemStatus to) {
        String text = UserService.blank(body);
        if (text == null) throw ApiException.badRequest("Write the comment");
        ItemComment c = new ItemComment();
        c.setItemId(w.getId());
        c.setBody(text);
        c.setStatusFrom(from);
        c.setStatusTo(to);
        c.setCreatedBy(me.userId());
        c.setCreatedByName(me.name());
        commentRows.save(c);
        String change = to == null ? null : (from == null ? to.label() : from.label() + " -> " + to.label());
        history.record(me, HistoryService.ITEM, w.getId(), w.getCode(), "COMMENT", change == null ? "Comment" : "Comment (" + change + ")",
                null, text);
        return c;
    }

    @Transactional
    public void delete(AuthUser me, Long id) {
        MasterService.requireAdmin(me);
        WorkItem w = items.findWithAllById(id).orElseThrow(() -> ApiException.notFound("Item"));
        String what = w.getHeader() + " [" + w.getStatus().label() + "]";
        items.delete(w);
        items.flush();
        history.record(me, HistoryService.ITEM, id, w.getCode(), "DELETE", null, what, null);
    }

    // ------------------------------------------------------------------ helpers
    /** The next number of this type, row-locked so two saves never share one. */
    private int nextNumber(ItemType type) {
        Integer n = jdbc.queryForObject("update item_counters set last_no = last_no + 1 where item_type = ? returning last_no",
                Integer.class, type.name());
        if (n == null) throw new IllegalStateException("No item counter for " + type);
        return n;
    }

    WorkItem load(AuthUser me, Long id) {
        WorkItem w = items.findWithAllById(id).orElseThrow(() -> ApiException.notFound("Item"));
        checkType(me, w.getItemType());
        if (me.isBrand() && (w.getBrand() == null || !w.getBrand().getId().equals(me.brandId()))) {
            throw ApiException.notFound("Item");
        }
        return w;
    }

    /** What anyone who may edit the item sets: the text, product, brand, feature and priority. */
    private void applyContent(AuthUser me, WorkItem w, ItemRequest r) {
        if (r.header() == null || r.header().isBlank()) throw ApiException.badRequest("Enter the header");
        w.setHeader(r.header().trim());
        w.setOverview(UserService.blank(r.overview()));
        w.setDescription(UserService.blank(r.description()));
        w.setImpactedAreas(UserService.blank(r.impactedAreas()));
        w.setTestCases(UserService.blank(r.testCases()));
        w.setPriority(r.priority() == null ? Priority.MEDIUM : r.priority());
        w.setProduct(r.productId() == null ? null
                : products.findById(r.productId()).orElseThrow(() -> ApiException.notFound("Product")));
        Long brandId = me.isBrand() ? me.brandId() : r.brandId();
        w.setBrand(brandId == null ? null : brands.findById(brandId).orElseThrow(() -> ApiException.notFound("Brand")));
        if (r.featureId() == null) {
            w.setFeature(null);
        } else {
            WorkItem f = items.findById(r.featureId()).orElseThrow(() -> ApiException.notFound("Feature"));
            if (f.getItemType() != ItemType.FEATURE) throw ApiException.badRequest(f.getCode() + " is not a feature");
            if (f.getId().equals(w.getId())) throw ApiException.badRequest("A feature cannot belong to itself");
            w.setFeature(f);
        }
    }

    /** What only the IANEL team (Evaluate &amp; assign) sets. */
    private void applyEvaluation(WorkItem w, ItemRequest r) {
        if (r.status() != null) w.setStatus(r.status());
        if (r.assignedToId() == null) {
            w.setAssignedTo(null);
        } else {
            AppUser a = users.findById(r.assignedToId()).orElseThrow(() -> ApiException.notFound("Assignee"));
            if (!a.getRole().internal() || !a.isActive()) {
                throw ApiException.badRequest("Assign it to an active member of the IANEL team");
            }
            w.setAssignedTo(a);
        }
        if (r.expectedStartDate() != null && r.expectedEndDate() != null && r.expectedEndDate().isBefore(r.expectedStartDate())) {
            throw ApiException.badRequest("The expected end date is before the start date");
        }
        w.setExpectedStartDate(r.expectedStartDate());
        w.setExpectedEndDate(r.expectedEndDate());
        w.setExpectedEffortPd(r.expectedEffortPd());
        w.setBranchDetails(UserService.blank(r.branchDetails()));
        w.setAnalysisNotes(UserService.blank(r.analysisNotes()));
    }

    /** Once a brand's products are set (Brands page), its items may only be for one of them. */
    private void checkProductOfBrand(WorkItem w) {
        if (w.getBrand() == null || w.getProduct() == null) return;
        List<Long> allowed = mapping.productsOf(w.getBrand().getId());
        if (!allowed.isEmpty() && !allowed.contains(w.getProduct().getId())) {
            throw ApiException.badRequest(w.getProduct().getName() + " is not one of " + w.getBrand().getName()
                    + "'s products. Choose another product, or add it to the brand under Brands.");
        }
    }

    /** A brand's item goes to someone who works on that brand (Users page); owners and admins can always take it. */
    private void checkAssigneeOfBrand(WorkItem w) {
        AppUser a = w.getAssignedTo();
        if (a == null || w.getBrand() == null || a.getRole().admin()) return;
        if (!mapping.brandsOf(a.getId()).contains(w.getBrand().getId())) {
            throw ApiException.badRequest(a.getName() + " does not work on " + w.getBrand().getName()
                    + ". Choose someone else, or add the brand to them under Users.");
        }
    }

    /** The values the history compares, as people read them (names, not ids). */
    private static Map<String, Object> snapshot(WorkItem w) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Header", w.getHeader());
        m.put("Overview", w.getOverview());
        m.put("Description", w.getDescription());
        m.put("Impacted areas", w.getImpactedAreas());
        m.put("Test cases", w.getTestCases());
        m.put("Branch details", w.getBranchDetails());
        m.put("Analysis notes", w.getAnalysisNotes());
        m.put("Product", w.getProduct() == null ? null : w.getProduct().getName());
        m.put("Brand", w.getBrand() == null ? null : w.getBrand().getName());
        m.put("Feature", w.getFeature() == null ? null : w.getFeature().getCode());
        m.put("Status", w.getStatus().label());
        m.put("Priority", w.getPriority());
        m.put("Assigned to", w.getAssignedTo() == null ? null : w.getAssignedTo().getName());
        m.put("Expected start date", w.getExpectedStartDate());
        m.put("Expected end date", w.getExpectedEndDate());
        m.put("Expected effort (PD)", w.getExpectedEffortPd());
        return m;
    }

    private ItemView view(AuthUser me, WorkItem w) {
        return new ItemView(w.getId(), w.getItemType(), w.getItemType().label(), w.getCode(), w.getHeader(), w.getOverview(),
                w.getDescription(), w.getImpactedAreas(), w.getTestCases(), w.getBranchDetails(), w.getAnalysisNotes(),
                w.getProduct() == null ? null : w.getProduct().getId(), w.getProduct() == null ? null : w.getProduct().getName(),
                w.getBrand() == null ? null : w.getBrand().getId(), w.getBrand() == null ? null : w.getBrand().getName(),
                w.getFeature() == null ? null : w.getFeature().getId(), w.getFeature() == null ? null : w.getFeature().getCode(),
                w.getFeature() == null ? null : w.getFeature().getHeader(), w.getStatus(), w.getStatus().label(), w.getPriority(),
                w.getAssignedTo() == null ? null : w.getAssignedTo().getId(), w.getAssignedTo() == null ? null : w.getAssignedTo().getName(),
                w.getCreatedBy().getId(), w.getCreatedBy().getName(), w.getCreatedAt(), w.getUpdatedBy(), w.getUpdatedAt(),
                w.getExpectedStartDate(), w.getExpectedEndDate(), w.getExpectedEffortPd(), w.getClosedAt(), w.getSource(),
                w.overdue(LocalDate.now()), w.getVersion(), canEdit(me, w), canEvaluate(me), me.isAdmin(),
                w.getId() == null ? 0 : commentRows.countByItemId(w.getId()), w.getId() == null ? 0 : fileRows.countByItemId(w.getId()));
    }

    private Specification<WorkItem> spec(AuthUser me, ItemFilter f) {
        Set<ItemType> types = allowedTypes(me);
        if (types.isEmpty()) throw ApiException.forbidden("You do not have access to any work items. Ask your admin.");
        if (f.type() != null) checkType(me, f.type());
        LocalDate today = LocalDate.now();
        return (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                root.fetch("product", JoinType.LEFT);
                root.fetch("brand", JoinType.LEFT);
                root.fetch("feature", JoinType.LEFT);
                root.fetch("assignedTo", JoinType.LEFT);
                root.fetch("createdBy", JoinType.LEFT);
            }
            List<Predicate> p = new ArrayList<>();
            p.add(f.type() != null ? cb.equal(root.get("itemType"), f.type()) : root.get("itemType").in(types));
            if (me.isBrand()) p.add(cb.equal(root.get("brand").get("id"), me.brandId()));
            if (f.productId() != null) p.add(cb.equal(root.get("product").get("id"), f.productId()));
            if (f.brandId() != null) p.add(cb.equal(root.get("brand").get("id"), f.brandId()));
            if (f.featureId() != null) p.add(cb.equal(root.get("feature").get("id"), f.featureId()));
            if (f.createdById() != null) p.add(cb.equal(root.get("createdBy").get("id"), f.createdById()));
            if (f.statuses() != null && !f.statuses().isEmpty()) p.add(root.get("status").in(f.statuses()));
            if (Boolean.TRUE.equals(f.unassigned())) p.add(cb.isNull(root.get("assignedTo")));
            else if (f.assignedToId() != null) p.add(cb.equal(root.get("assignedTo").get("id"), f.assignedToId()));
            if (Boolean.TRUE.equals(f.open()) || Boolean.TRUE.equals(f.overdue())) {
                p.add(cb.not(root.get("status").in(ItemStatus.CLOSED)));
            }
            if (Boolean.TRUE.equals(f.overdue())) p.add(cb.lessThan(root.get("expectedEndDate"), today));
            if (f.from() != null) p.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.from().atStartOfDay()));
            if (f.to() != null) p.add(cb.lessThan(root.get("createdAt"), f.to().plusDays(1).atStartOfDay()));
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("header")), like, '\\'), cb.like(cb.lower(root.get("code")), like, '\\')));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
    }
}
