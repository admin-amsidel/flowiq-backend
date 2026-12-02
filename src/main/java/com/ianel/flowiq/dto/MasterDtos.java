/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.dto;

import com.ianel.flowiq.entity.Brand;
import com.ianel.flowiq.entity.Role;
import com.ianel.flowiq.repository.WorkItemRepository.FeatureRef;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/** Brands, products and the choices the item and document forms offer. */
public final class MasterDtos {

    private MasterDtos() {
    }

    public record BrandRequest(@NotBlank(message = "Enter a code") @Size(max = 20)
                               @Pattern(regexp = "[A-Za-z0-9_-]+", message = "The code may only have letters, numbers, - and _") String code,
                               @NotBlank(message = "Enter the name") @Size(max = 150) String name,
                               @Size(max = 120) String contactName,
                               @Email(message = "Enter a valid email") @Size(max = 150) String contactEmail,
                               @Size(max = 30) String contactPhone,
                               Boolean active,
                               List<Long> productIds) {
    }

    /** A brand with the products it uses. */
    public record BrandView(Long id, String code, String name, String contactName, String contactEmail, String contactPhone,
                            boolean active, LocalDateTime createdAt, List<Long> productIds) {

        public static BrandView of(Brand b, List<Long> productIds) {
            return new BrandView(b.getId(), b.getCode(), b.getName(), b.getContactName(), b.getContactEmail(),
                    b.getContactPhone(), b.isActive(), b.getCreatedAt(), productIds);
        }
    }

    public record ProductRequest(@NotBlank(message = "Enter a code") @Size(max = 20)
                                 @Pattern(regexp = "[A-Za-z0-9_-]+", message = "The code may only have letters, numbers, - and _") String code,
                                 @NotBlank(message = "Enter the name") @Size(max = 150) String name,
                                 @Size(max = 1000) String description,
                                 Boolean active) {
    }

    public record Option(String value, String label) {
    }

    public record StatusOption(String value, String label, boolean closed) {
    }

    public record TypeOption(String value, String label, String prefix, String menu) {
    }

    public record Ref(Long id, String code, String name) {
    }

    /** A brand to choose, with its products (empty = it has none set, so any product). */
    public record BrandRef(Long id, String code, String name, List<Long> productIds) {
    }

    /** Someone to assign: brandIds are the brands they work on (owners and admins: every brand). */
    public record UserRef(Long id, String userId, String name, Role role, List<Long> brandIds) {
    }

    /** Everything the forms and filters choose from, for the signed-in person. */
    public record Lookups(List<Ref> products, List<BrandRef> brands, List<UserRef> assignees, List<FeatureRef> features,
                          List<TypeOption> types, List<StatusOption> statuses, List<Option> priorities,
                          boolean canEvaluate, boolean canDelete, Long myBrandId) {
    }
}
