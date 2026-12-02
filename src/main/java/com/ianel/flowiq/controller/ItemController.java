/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.controller;

import com.ianel.flowiq.dto.ActivityDtos.AttachmentView;
import com.ianel.flowiq.dto.ActivityDtos.CommentRequest;
import com.ianel.flowiq.dto.ActivityDtos.CommentView;
import com.ianel.flowiq.dto.HistoryView;
import com.ianel.flowiq.dto.ItemDtos.ItemDraft;
import com.ianel.flowiq.dto.ItemDtos.ItemFilter;
import com.ianel.flowiq.dto.ItemDtos.ItemRequest;
import com.ianel.flowiq.dto.ItemDtos.ItemRow;
import com.ianel.flowiq.dto.ItemDtos.ItemView;
import com.ianel.flowiq.entity.ItemType;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.service.ItemActivityService;
import com.ianel.flowiq.service.ItemService;
import com.ianel.flowiq.service.PdfService;
import com.ianel.flowiq.service.TemplateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Work items. Which types someone may use follows their menus (Features, Bugs... or All items), checked in
 * ItemService, so there is no single @Checkpoint here.
 */
@RestController
@RequestMapping("/api/items")
@RequiredArgsConstructor
public class ItemController {

    private final ItemService items;
    private final PdfService pdf;
    private final ItemActivityService activity;
    private final TemplateService templates;

    /**
     * The FLOWIQ format of a work-item PDF for this category, to fill in: format=docx (Word, then "Save as PDF") or pdf.
     * The team-only fields are in it only for people who may set them.
     */
    @GetMapping("/template/{type}")
    public ResponseEntity<byte[]> template(@AuthenticationPrincipal AuthUser me, @PathVariable ItemType type,
                                           @RequestParam(defaultValue = "docx") String format) {
        if (!items.allowedTypes(me).contains(type)) {
            throw ApiException.forbidden("You do not have access to " + type.label().toLowerCase() + "s");
        }
        boolean pdfFormat = "pdf".equalsIgnoreCase(format);
        byte[] body = pdfFormat ? templates.pdf(type, items.canEvaluate(me)) : templates.docx(type, items.canEvaluate(me));
        String name = TemplateService.fileName(type, pdfFormat ? "pdf" : "docx");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(pdfFormat ? "application/pdf"
                        : "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(body);
    }

    // ------------------------------------------------------------------ comments
    @GetMapping("/{id}/comments")
    public List<CommentView> comments(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return activity.comments(me, id);
    }

    @PostMapping("/{id}/comments")
    public CommentView addComment(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @Valid @RequestBody CommentRequest req) {
        return activity.addComment(me, id, req.body());
    }

    /** Owners and admins only. */
    @DeleteMapping("/{id}/comments/{commentId}")
    public void deleteComment(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long commentId) {
        activity.deleteComment(me, id, commentId);
    }

    // ------------------------------------------------------------------ files (proof, screenshots, architecture)
    @GetMapping("/{id}/attachments")
    public List<AttachmentView> attachments(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return activity.attachments(me, id);
    }

    /** PDF, Word, Excel, PowerPoint, images, CSV, TXT or ZIP; on the item, or on one of its comments (commentId). */
    @PostMapping(path = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AttachmentView upload(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @RequestParam("file") MultipartFile file,
                                 @RequestParam(required = false) String description, @RequestParam(required = false) Long commentId) {
        return activity.upload(me, id, file, description, commentId);
    }

    /** The file: PDFs and images open in the browser, everything else downloads. */
    @GetMapping("/{id}/attachments/{fileId}")
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long fileId) {
        ItemActivityService.Download d = activity.download(me, id, fileId);
        ContentDisposition disposition = (d.viewable() ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(d.info().fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.info().contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .body(d.data());
    }

    /** Owners and admins only. */
    @DeleteMapping("/{id}/attachments/{fileId}")
    public void deleteFile(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @PathVariable Long fileId) {
        activity.deleteFile(me, id, fileId);
    }

    @GetMapping
    public List<ItemRow> list(@AuthenticationPrincipal AuthUser me, @ModelAttribute ItemFilter filter) {
        return items.list(me, filter);
    }

    @GetMapping("/{id}")
    public ItemView get(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return items.get(me, id);
    }

    @GetMapping("/code/{code}")
    public ItemView byCode(@AuthenticationPrincipal AuthUser me, @PathVariable String code) {
        return items.getByCode(me, code);
    }

    @GetMapping("/{id}/history")
    public List<HistoryView> history(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        return items.history(me, id);
    }

    @PostMapping
    public ItemView create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody ItemRequest req) {
        return items.create(me, req);
    }

    @PutMapping("/{id}")
    public ItemView update(@AuthenticationPrincipal AuthUser me, @PathVariable Long id, @Valid @RequestBody ItemRequest req) {
        return items.update(me, id, req);
    }

    /** Admins only (checked in ItemService). */
    @DeleteMapping("/{id}")
    public void delete(@AuthenticationPrincipal AuthUser me, @PathVariable Long id) {
        items.delete(me, id);
    }

    /** Reads a PDF into a draft item (nothing is saved, and the PDF is not kept): the form opens filled in. */
    @PostMapping(path = "/read-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ItemDraft readPdf(@AuthenticationPrincipal AuthUser me, @RequestParam("file") MultipartFile file,
                             @RequestParam(required = false) ItemType type) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("Choose a PDF to upload");
        try {
            return pdf.readItem(me, file.getBytes(), type == null ? ItemType.BUG : type, items.canEvaluate(me));
        } catch (IOException e) {
            throw ApiException.badRequest("The file could not be read");
        }
    }
}
