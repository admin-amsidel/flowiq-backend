/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.MasterDtos.BrandRef;
import com.ianel.flowiq.dto.MasterDtos.BrandRequest;
import com.ianel.flowiq.dto.MasterDtos.BrandView;
import com.ianel.flowiq.dto.MasterDtos.Lookups;
import com.ianel.flowiq.dto.MasterDtos.Option;
import com.ianel.flowiq.dto.MasterDtos.ProductRequest;
import com.ianel.flowiq.dto.MasterDtos.Ref;
import com.ianel.flowiq.dto.MasterDtos.StatusOption;
import com.ianel.flowiq.dto.MasterDtos.TypeOption;
import com.ianel.flowiq.dto.MasterDtos.UserRef;
import com.ianel.flowiq.entity.Brand;
import com.ianel.flowiq.entity.ItemStatus;
import com.ianel.flowiq.entity.ItemType;
import com.ianel.flowiq.entity.Priority;
import com.ianel.flowiq.entity.Product;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.AppUserRepository;
import com.ianel.flowiq.repository.BrandRepository;
import com.ianel.flowiq.repository.ProductRepository;
import com.ianel.flowiq.repository.WorkItemRepository;
import com.ianel.flowiq.repository.WorkItemRepository.FeatureRef;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.security.Menus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Objects;

/** Brands and products (created and changed by those with the menu, deleted by admins only) and the form choices. */
@Service
@RequiredArgsConstructor
public class MasterService {

    private final BrandRepository brands;
    private final ProductRepository products;
    private final AppUserRepository users;
    private final WorkItemRepository items;
    private final MenuAccessService menuAccess;
    private final HistoryService history;
    private final MappingService mapping;

    // ------------------------------------------------------------------ brands
    /** Every brand with the products it uses. */
    @Transactional(readOnly = true)
    public List<BrandView> brands() {
        Map<Long, List<Long>> products = mapping.productsByBrand();
        return brands.findAllByOrderByNameAsc().stream().map(b -> BrandView.of(b, products.getOrDefault(b.getId(), List.of()))).toList();
    }

    @Transactional
    public BrandView saveBrand(AuthUser me, Long id, BrandRequest req) {
        Brand b = id == null ? new Brand() : brands.findById(id).orElseThrow(() -> ApiException.notFound("Brand"));
        String code = req.code().trim().toUpperCase();
        if (!code.equalsIgnoreCase(Objects.toString(b.getCode(), "")) && brands.existsByCodeIgnoreCase(code)) {
            throw ApiException.conflict("Brand code " + code + " is already used");
        }
        String before = describe(b);
        String productsBefore = id == null ? null : productNames(mapping.productsOf(id));
        b.setCode(code);
        b.setName(req.name().trim());
        b.setContactName(UserService.blank(req.contactName()));
        b.setContactEmail(UserService.blank(req.contactEmail()));
        b.setContactPhone(UserService.blank(req.contactPhone()));
        b.setActive(req.active() == null || req.active());
        brands.save(b);
        List<Long> productIds = req.productIds() == null ? List.of() : req.productIds().stream().distinct().toList();
        for (Long p : productIds) {
            if (!products.existsById(p)) throw ApiException.notFound("Product " + p);
        }
        mapping.setProducts(b.getId(), productIds);
        if (id == null) {
            history.record(me, HistoryService.BRAND, b.getId(), code, "CREATE", null, null,
                    describe(b) + (productIds.isEmpty() ? "" : ", products " + productNames(productIds)));
        } else {
            history.changes(me, HistoryService.BRAND, b.getId(), code).field("brand", before, describe(b))
                    .field("Products", productsBefore, productNames(productIds));
        }
        return BrandView.of(b, productIds);
    }

    private String productNames(List<Long> ids) {
        if (ids.isEmpty()) return null;
        return products.findAllById(ids).stream().map(Product::getName).sorted().collect(Collectors.joining(", "));
    }

    @Transactional
    public void deleteBrand(AuthUser me, Long id) {
        requireAdmin(me);
        Brand b = brands.findById(id).orElseThrow(() -> ApiException.notFound("Brand"));
        brands.delete(b);
        brands.flush();
        history.record(me, HistoryService.BRAND, id, b.getCode(), "DELETE", null, describe(b), null);
    }

    // ------------------------------------------------------------------ products
    @Transactional(readOnly = true)
    public List<Product> products() {
        return products.findAllByOrderByNameAsc();
    }

    @Transactional
    public Product saveProduct(AuthUser me, Long id, ProductRequest req) {
        Product p = id == null ? new Product() : products.findById(id).orElseThrow(() -> ApiException.notFound("Product"));
        String code = req.code().trim().toUpperCase();
        if (!code.equalsIgnoreCase(Objects.toString(p.getCode(), "")) && products.existsByCodeIgnoreCase(code)) {
            throw ApiException.conflict("Product code " + code + " is already used");
        }
        String before = p.getName() == null ? null : p.getName() + (p.isActive() ? "" : " (inactive)");
        p.setCode(code);
        p.setName(req.name().trim());
        p.setDescription(UserService.blank(req.description()));
        p.setActive(req.active() == null || req.active());
        products.save(p);
        String after = p.getName() + (p.isActive() ? "" : " (inactive)");
        if (id == null) history.record(me, HistoryService.PRODUCT, p.getId(), code, "CREATE", null, null, after);
        else history.changes(me, HistoryService.PRODUCT, p.getId(), code).field("product", before, after);
        return p;
    }

    @Transactional
    public void deleteProduct(AuthUser me, Long id) {
        requireAdmin(me);
        Product p = products.findById(id).orElseThrow(() -> ApiException.notFound("Product"));
        products.delete(p);
        products.flush();
        history.record(me, HistoryService.PRODUCT, id, p.getCode(), "DELETE", null, p.getName(), null);
    }

    // ------------------------------------------------------------------ form choices
    @Transactional(readOnly = true)
    public Lookups lookups(AuthUser me) {
        List<Ref> productRefs = products.findAllByOrderByNameAsc().stream().filter(Product::isActive)
                .map(p -> new Ref(p.getId(), p.getCode(), p.getName())).toList();
        Map<Long, List<Long>> brandProducts = mapping.productsByBrand();
        List<BrandRef> brandRefs = brands.findAllByOrderByNameAsc().stream()
                .filter(b -> b.isActive() && (!me.isBrand() || b.getId().equals(me.brandId())))
                .map(b -> new BrandRef(b.getId(), b.getCode(), b.getName(), brandProducts.getOrDefault(b.getId(), List.of()))).toList();
        Map<Long, List<Long>> userBrands = mapping.brandsByUser();
        List<UserRef> assignees = me.isBrand() ? List.of() : users.findAllByOrderByNameAsc().stream()
                .filter(u -> u.isActive() && u.getRole().internal())
                .map(u -> new UserRef(u.getId(), u.getUserId(), u.getName(), u.getRole(), userBrands.getOrDefault(u.getId(), List.of())))
                .toList();
        List<FeatureRef> features = items.refsOfType(ItemType.FEATURE).stream()
                .filter(f -> !me.isBrand() || Objects.equals(f.brandId(), me.brandId()) || f.brandId() == null)
                .toList();
        List<TypeOption> types = Arrays.stream(ItemType.values())
                .filter(t -> menuAccess.can(me, Menus.TYPE_MENU.get(t), Menus.ITEMS_ALL))
                .map(t -> new TypeOption(t.name(), t.label(), t.prefix(), Menus.TYPE_MENU.get(t))).toList();
        List<StatusOption> statuses = Arrays.stream(ItemStatus.values())
                .map(s -> new StatusOption(s.name(), s.label(), s.closed())).toList();
        List<Option> priorities = Arrays.stream(Priority.values())
                .map(p -> new Option(p.name(), p.name().charAt(0) + p.name().substring(1).toLowerCase())).toList();
        return new Lookups(productRefs, brandRefs, assignees, features, types, statuses, priorities,
                menuAccess.can(me, Menus.ITEM_EVALUATE), me.isAdmin(), me.brandId());
    }

    static void requireAdmin(AuthUser me) {
        if (!me.isAdmin()) {
            throw ApiException.forbidden("Only an admin may delete");
        }
    }

    private static String describe(Brand b) {
        return b.getName() == null ? null : b.getName() + (b.getContactEmail() == null ? "" : " <" + b.getContactEmail() + ">")
                + (b.isActive() ? "" : " (inactive)");
    }
}
