/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.controller;

import com.ianel.flowiq.dto.MasterDtos.BrandRequest;
import com.ianel.flowiq.dto.MasterDtos.BrandView;
import com.ianel.flowiq.dto.MasterDtos.Lookups;
import com.ianel.flowiq.dto.MasterDtos.ProductRequest;
import com.ianel.flowiq.entity.Product;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.security.Checkpoint;
import com.ianel.flowiq.security.Menus;
import com.ianel.flowiq.service.MasterService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Brands, products and the choices every form needs. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MasterController {

    private final MasterService masters;

    /** Everyone signed in: products, brands, assignees, features, types, statuses, and what they may do. */
    @GetMapping("/lookups")
    public Lookups lookups(@AuthenticationPrincipal AuthUser me) {
        return masters.lookups(me);
    }

    @GetMapping("/brands")
    @Checkpoint(Menus.BRANDS)
    public List<BrandView> brands() {
        return masters.brands();
    }

    @PostMapping("/brands")
    @Checkpoint(Menus.BRANDS)
    public BrandView createBrand(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody BrandRequest req) {
        return masters.saveBrand(me, null, req);
    }

    @PutMapping("/brands/{id}")
    @Checkpoint(Menus.BRANDS)
    public BrandView updateBrand(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @Valid @RequestBody BrandRequest req) {
        return masters.saveBrand(me, id, req);
    }

    @DeleteMapping("/brands/{id}")
    @Checkpoint(Menus.BRANDS)
    public void deleteBrand(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        masters.deleteBrand(me, id);
    }

    @GetMapping("/products")
    @Checkpoint(Menus.PRODUCTS)
    public List<Product> products() {
        return masters.products();
    }

    @PostMapping("/products")
    @Checkpoint(Menus.PRODUCTS)
    public Product createProduct(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ProductRequest req) {
        return masters.saveProduct(me, null, req);
    }

    @PutMapping("/products/{id}")
    @Checkpoint(Menus.PRODUCTS)
    public Product updateProduct(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @Valid @RequestBody ProductRequest req) {
        return masters.saveProduct(me, id, req);
    }

    @DeleteMapping("/products/{id}")
    @Checkpoint(Menus.PRODUCTS)
    public void deleteProduct(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        masters.deleteProduct(me, id);
    }
}
