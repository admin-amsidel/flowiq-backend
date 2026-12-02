/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.controller;

import com.ianel.flowiq.dto.DocumentDtos.AssetView;
import com.ianel.flowiq.dto.DocumentDtos.DocumentRequest;
import com.ianel.flowiq.dto.DocumentDtos.DocumentRow;
import com.ianel.flowiq.dto.DocumentDtos.DocumentView;
import com.ianel.flowiq.dto.DocumentDtos.ImportResult;
import com.ianel.flowiq.dto.DocumentDtos.SectionRequest;
import com.ianel.flowiq.dto.DocumentDtos.SectionView;
import com.ianel.flowiq.dto.HistoryView;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.security.Checkpoint;
import com.ianel.flowiq.security.Menus;
import com.ianel.flowiq.service.DocumentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Functionality documents, their sections, images and diagrams, and PDF import. */
@RestController
@RequestMapping("/api/documents")
@Checkpoint(Menus.DOCUMENTS)
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documents;

    @GetMapping
    public List<DocumentRow> list(@AuthenticationPrincipal AuthUser me) {
        return documents.list(me);
    }

    @GetMapping("/{id}")
    public DocumentView get(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return documents.get(me, id);
    }

    @GetMapping("/{id}/history")
    public List<HistoryView> history(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return documents.history(me, id);
    }

    @PostMapping
    public DocumentView create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody DocumentRequest req) {
        return documents.create(me, req);
    }

    @PutMapping("/{id}")
    public DocumentView update(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @Valid @RequestBody DocumentRequest req) {
        return documents.update(me, id, req);
    }

    @DeleteMapping("/{id}")
    public void delete(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        documents.delete(me, id);
    }

    @PostMapping("/{id}/sections")
    public SectionView addSection(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @Valid @RequestBody SectionRequest req) {
        return documents.addSection(me, id, req);
    }

    @PutMapping("/{id}/sections/{sectionId}")
    public SectionView updateSection(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long sectionId,
                                     @Valid @RequestBody SectionRequest req) {
        return documents.updateSection(me, id, sectionId, req);
    }

    @DeleteMapping("/{id}/sections/{sectionId}")
    public void deleteSection(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long sectionId) {
        documents.deleteSection(me, id, sectionId);
    }

    @PutMapping("/{id}/sections-order")
    public DocumentView reorder(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @RequestBody List<Long> sectionIds) {
        return documents.reorder(me, id, sectionIds);
    }

    /** An image or diagram for a section (sectionId) or the whole document. */
    @PostMapping(path = "/{id}/assets", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AssetView upload(@AuthenticationPrincipal AuthUser me, @PathVariable Long id,
                            @RequestParam(required = false) Long sectionId, @RequestParam("file") MultipartFile file,
                            @RequestParam(required = false) String caption) {
        return documents.upload(me, id, sectionId, file, caption);
    }

    @GetMapping("/{id}/assets/{assetId}")
    public ResponseEntity<byte[]> asset(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long assetId) {
        DocumentService.Asset a = documents.asset(me, id, assetId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(a.info().contentType()))
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + a.info().fileName().replace("\"", "") + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; sandbox")
                .body(a.data());
    }

    @DeleteMapping("/{id}/assets/{assetId}")
    public void deleteAsset(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long assetId) {
        documents.deleteAsset(me, id, assetId);
    }

    /** A PDF into a new document: its text into sections, its images and diagrams kept; the PDF itself is not kept. */
    @PostMapping(path = "/import-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportResult importNew(@AuthenticationPrincipal AuthUser me, @RequestParam("file") MultipartFile file,
                                  @RequestParam(required = false) String title, @RequestParam(required = false) Long productId,
                                  @RequestParam(required = false) Long brandId, @RequestParam(required = false) Long workItemId,
                                  @RequestParam(required = false) String versionLabel,
                                  @RequestParam(defaultValue = "true") boolean images,
                                  @RequestParam(defaultValue = "false") boolean pageSnapshots) {
        return documents.importPdf(me, file, null,
                new DocumentRequest(title, productId, brandId, workItemId, versionLabel, null, null), images, pageSnapshots);
    }

    /** A PDF's sections added at the end of an existing document. */
    @PostMapping(path = "/{id}/import-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportResult importInto(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @RequestParam("file") MultipartFile file,
                                   @RequestParam(defaultValue = "true") boolean images,
                                   @RequestParam(defaultValue = "false") boolean pageSnapshots) {
        return documents.importPdf(me, file, id, null, images, pageSnapshots);
    }
}
