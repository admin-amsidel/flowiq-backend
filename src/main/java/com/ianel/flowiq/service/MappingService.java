/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * The brand -> product and team member -> brand mappings (tables brand_products and user_brands):
 * which products each brand uses, and which brands each Manager / Developer / Tester works on.
 */
@Service
@RequiredArgsConstructor
public class MappingService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Map<Long, List<Long>> productsByBrand() {
        return pairs("select brand_id, product_id from brand_products order by brand_id, product_id");
    }

    @Transactional(readOnly = true)
    public List<Long> productsOf(Long brandId) {
        return jdbc.queryForList("select product_id from brand_products where brand_id = ? order by product_id", Long.class, brandId);
    }

    @Transactional
    public void setProducts(Long brandId, Collection<Long> productIds) {
        jdbc.update("delete from brand_products where brand_id = ?", brandId);
        for (Long p : new LinkedHashSet<>(productIds)) {
            jdbc.update("insert into brand_products (brand_id, product_id) values (?, ?)", brandId, p);
        }
    }

    @Transactional(readOnly = true)
    public Map<Long, List<Long>> brandsByUser() {
        return pairs("select user_id, brand_id from user_brands order by user_id, brand_id");
    }

    @Transactional(readOnly = true)
    public List<Long> brandsOf(Long userId) {
        return jdbc.queryForList("select brand_id from user_brands where user_id = ? order by brand_id", Long.class, userId);
    }

    @Transactional
    public void setBrands(Long userId, Collection<Long> brandIds) {
        jdbc.update("delete from user_brands where user_id = ?", userId);
        for (Long b : new LinkedHashSet<>(brandIds)) {
            jdbc.update("insert into user_brands (user_id, brand_id) values (?, ?)", userId, b);
        }
    }

    private Map<Long, List<Long>> pairs(String sql) {
        Map<Long, List<Long>> out = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            out.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getLong(2));
        });
        return out;
    }
}
