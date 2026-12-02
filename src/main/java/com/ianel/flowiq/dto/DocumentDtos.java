/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.dto;

import com.ianel.flowiq.entity.Source;
import com.ianel.flowiq.repository.DocumentAssetRepository.AssetInfo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/** Functionality documents, their sections and their images / diagrams. */
public final class DocumentDtos {

    private DocumentDtos() {
    }

    public record DocumentRequest(@NotBlank(message = "Enter the title") @Size(max = 250) String title,
                                  Long productId, Long brandId, Long workItemId,
                                  @Size(max = 30) String versionLabel, String summary, Long version) {
    }

    public record SectionRequest(@NotBlank(message = "Enter the heading") @Size(max = 300) String heading, String content) {
    }

    public record AssetView(Long id, Long sectionId, String fileName, String contentType, long sizeBytes, String caption,
                            String createdBy, LocalDateTime createdAt) {

        public static AssetView of(AssetInfo a) {
            return new AssetView(a.id(), a.sectionId(), a.fileName(), a.contentType(), a.sizeBytes(), a.caption(),
                    a.createdBy(), a.createdAt());
        }
    }

    public record SectionView(Long id, int sortOrder, String heading, String content, LocalDateTime updatedAt,
                              List<AssetView> assets) {
    }

    public record DocumentView(Long id, String title, Long productId, String productName, Long brandId, String brandName,
                               Long workItemId, String workItemCode, String workItemHeader, String versionLabel,
                               String summary, Source source, String createdBy, LocalDateTime createdAt, String updatedBy,
                               LocalDateTime updatedAt, long version, List<SectionView> sections,
                               List<AssetView> documentAssets, boolean canEdit, boolean canDelete) {
    }

    public record DocumentRow(Long id, String title, Long productId, String productName, String brandName,
                              String workItemCode, String versionLabel, Source source, String createdBy,
                              LocalDateTime createdAt, String updatedBy, LocalDateTime updatedAt) {
    }

    public record ImportResult(DocumentView document, int sections, int images, int pages) {
    }
}
