/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.DocumentDtos.AssetView;
import com.ianel.flowiq.dto.DocumentDtos.DocumentRequest;
import com.ianel.flowiq.dto.DocumentDtos.DocumentRow;
import com.ianel.flowiq.dto.DocumentDtos.DocumentView;
import com.ianel.flowiq.dto.DocumentDtos.ImportResult;
import com.ianel.flowiq.dto.DocumentDtos.SectionRequest;
import com.ianel.flowiq.dto.DocumentDtos.SectionView;
import com.ianel.flowiq.dto.HistoryView;
import com.ianel.flowiq.entity.Document;
import com.ianel.flowiq.entity.DocumentAsset;
import com.ianel.flowiq.entity.DocumentSection;
import com.ianel.flowiq.entity.Source;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.BrandRepository;
import com.ianel.flowiq.repository.ChangeEntryRepository;
import com.ianel.flowiq.repository.DocumentAssetRepository;
import com.ianel.flowiq.repository.DocumentAssetRepository.AssetInfo;
import com.ianel.flowiq.repository.DocumentRepository;
import com.ianel.flowiq.repository.DocumentSectionRepository;
import com.ianel.flowiq.repository.ProductRepository;
import com.ianel.flowiq.repository.WorkItemRepository;
import com.ianel.flowiq.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Functionality documents: typed in section by section, or read from a PDF (the text into sections, the images and
 * diagrams kept with their section; the PDF itself is not kept). Images can be added to any section by hand. Brand
 * logins (when given the menu) only read their own brand's documents. Only admins delete.
 */
@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final Map<String, String> IMAGE_TYPES = Map.of(
            "png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg", "gif", "image/gif", "webp", "image/webp",
            "svg", "image/svg+xml", "bmp", "image/bmp");

    private final DocumentRepository documents;
    private final DocumentSectionRepository sections;
    private final DocumentAssetRepository assets;
    private final ProductRepository products;
    private final BrandRepository brands;
    private final WorkItemRepository items;
    private final ChangeEntryRepository historyRows;
    private final HistoryService history;
    private final PdfService pdf;

    @Value("${app.upload.max-image-bytes:10485760}")
    private long maxImageBytes;

    // ------------------------------------------------------------------ reading
    @Transactional(readOnly = true)
    public List<DocumentRow> list(AuthUser me) {
        return documents.findAllByOrderByUpdatedAtDescCreatedAtDesc().stream()
                .filter(d -> visible(me, d))
                .map(d -> new DocumentRow(d.getId(), d.getTitle(), d.getProduct() == null ? null : d.getProduct().getId(),
                        d.getProduct() == null ? null : d.getProduct().getName(), d.getBrand() == null ? null : d.getBrand().getName(),
                        d.getWorkItem() == null ? null : d.getWorkItem().getCode(), d.getVersionLabel(), d.getSource(),
                        d.getCreatedBy(), d.getCreatedAt(), d.getUpdatedBy(), d.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public DocumentView get(AuthUser me, Long id) {
        return view(me, load(me, id));
    }

    @Transactional(readOnly = true)
    public List<HistoryView> history(AuthUser me, Long id) {
        load(me, id);
        return historyRows.findByEntityTypeAndEntityIdOrderByChangedAtDescIdDesc(HistoryService.DOCUMENT, id).stream()
                .map(HistoryView::of).toList();
    }

    /** An image's bytes, for the page to show (the browser fetches it with the login token). */
    @Transactional(readOnly = true)
    public Asset asset(AuthUser me, Long documentId, Long assetId) {
        load(me, documentId);
        AssetInfo info = assets.info(assetId).filter(a -> a.documentId().equals(documentId))
                .orElseThrow(() -> ApiException.notFound("Image"));
        return new Asset(info, assets.data(assetId));
    }

    public record Asset(AssetInfo info, byte[] data) {
    }

    // ------------------------------------------------------------------ the document
    @Transactional
    public DocumentView create(AuthUser me, DocumentRequest r) {
        requireEditor(me);
        Document d = new Document();
        d.setCreatedBy(me.userId());
        apply(d, r);
        documents.save(d);
        history.record(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId(), "CREATE", null, null, d.getTitle());
        return view(me, d);
    }

    @Transactional
    public DocumentView update(AuthUser me, Long id, DocumentRequest r) {
        requireEditor(me);
        Document d = load(me, id);
        if (r.version() != null && r.version() != d.getVersion()) {
            throw ApiException.conflict("Someone else changed this document meanwhile. Open it again and repeat your change.");
        }
        String[] before = describe(d);
        apply(d, r);
        String[] after = describe(d);
        HistoryService.Changes c = history.changes(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId());
        String[] names = {"Title", "Product", "Brand", "Linked item", "Version", "Summary"};
        for (int i = 0; i < names.length; i++) c.field(names[i], before[i], after[i]);
        if (c.count() > 0) touch(me, d);
        documents.saveAndFlush(d);
        return view(me, d);
    }

    @Transactional
    public void delete(AuthUser me, Long id) {
        MasterService.requireAdmin(me);
        Document d = load(me, id);
        documents.delete(d);
        documents.flush();
        history.record(me, HistoryService.DOCUMENT, id, "DOC" + id, "DELETE", null, d.getTitle(), null);
    }

    // ------------------------------------------------------------------ sections
    @Transactional
    public SectionView addSection(AuthUser me, Long documentId, SectionRequest r) {
        requireEditor(me);
        Document d = load(me, documentId);
        DocumentSection s = new DocumentSection();
        s.setDocumentId(d.getId());
        s.setSortOrder(sections.maxSortOrder(d.getId()) + 10);
        s.setHeading(r.heading().trim());
        s.setContent(UserService.blank(r.content()));
        sections.save(s);
        history.record(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId(), "ADD_SECTION", "Section", null, s.getHeading());
        touch(me, d);
        return new SectionView(s.getId(), s.getSortOrder(), s.getHeading(), s.getContent(), s.getUpdatedAt(), List.of());
    }

    @Transactional
    public SectionView updateSection(AuthUser me, Long documentId, Long sectionId, SectionRequest r) {
        requireEditor(me);
        Document d = load(me, documentId);
        DocumentSection s = section(d, sectionId);
        HistoryService.Changes c = history.changes(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId());
        c.field("Section heading", s.getHeading(), r.heading().trim());
        c.field("Section \"" + r.heading().trim() + "\"", s.getContent(), UserService.blank(r.content()));
        s.setHeading(r.heading().trim());
        s.setContent(UserService.blank(r.content()));
        if (c.count() > 0) {
            s.setUpdatedAt(LocalDateTime.now());
            touch(me, d);
        }
        List<AssetView> its = assets.infoByDocument(d.getId()).stream()
                .filter(a -> sectionId.equals(a.sectionId())).map(AssetView::of).toList();
        return new SectionView(s.getId(), s.getSortOrder(), s.getHeading(), s.getContent(), s.getUpdatedAt(), its);
    }

    @Transactional
    public void deleteSection(AuthUser me, Long documentId, Long sectionId) {
        MasterService.requireAdmin(me);
        Document d = load(me, documentId);
        DocumentSection s = section(d, sectionId);
        sections.delete(s);
        sections.flush();
        history.record(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId(), "DELETE_SECTION", "Section", s.getHeading(), null);
        touch(me, d);
    }

    /** New order of the sections: every section id of the document, top to bottom. */
    @Transactional
    public DocumentView reorder(AuthUser me, Long documentId, List<Long> ids) {
        requireEditor(me);
        Document d = load(me, documentId);
        List<DocumentSection> all = sections.findByDocumentIdOrderBySortOrderAscIdAsc(d.getId());
        if (ids == null || ids.size() != all.size() || !all.stream().map(DocumentSection::getId).collect(Collectors.toSet()).containsAll(ids)) {
            throw ApiException.badRequest("Send every section of the document, in the new order");
        }
        Map<Long, DocumentSection> byId = all.stream().collect(Collectors.toMap(DocumentSection::getId, s -> s));
        for (int i = 0; i < ids.size(); i++) byId.get(ids.get(i)).setSortOrder((i + 1) * 10);
        history.record(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId(), "REORDER", "Sections", null, null);
        touch(me, d);
        sections.flush();
        return view(me, d);
    }

    // ------------------------------------------------------------------ images and diagrams
    @Transactional
    public AssetView upload(AuthUser me, Long documentId, Long sectionId, MultipartFile file, String caption) {
        requireEditor(me);
        Document d = load(me, documentId);
        if (sectionId != null) section(d, sectionId);
        if (file == null || file.isEmpty()) throw ApiException.badRequest("Choose an image to upload");
        if (file.getSize() > maxImageBytes) {
            throw ApiException.badRequest("The image is too large (" + (maxImageBytes / 1024 / 1024) + " MB at most)");
        }
        String name = file.getOriginalFilename() == null ? "image" : file.getOriginalFilename().replaceAll("[\\\\/]", "_");
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        String type = IMAGE_TYPES.get(ext);
        if (type == null) throw ApiException.badRequest("Upload an image: PNG, JPG, GIF, WEBP, SVG or BMP");
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest("The file could not be read");
        }
        DocumentAsset a = saveAsset(me, d.getId(), sectionId, name, type, data, caption);
        history.record(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId(), "UPLOAD", "Image", null, name);
        touch(me, d);
        return new AssetView(a.getId(), a.getSectionId(), a.getFileName(), a.getContentType(), a.getSizeBytes(), a.getCaption(),
                a.getCreatedBy(), a.getCreatedAt());
    }

    @Transactional
    public void deleteAsset(AuthUser me, Long documentId, Long assetId) {
        MasterService.requireAdmin(me);
        Document d = load(me, documentId);
        AssetInfo info = assets.info(assetId).filter(a -> a.documentId().equals(d.getId()))
                .orElseThrow(() -> ApiException.notFound("Image"));
        assets.deleteById(assetId);
        history.record(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId(), "DELETE_IMAGE", "Image", info.fileName(), null);
        touch(me, d);
    }

    // ------------------------------------------------------------------ PDF import
    /**
     * Reads a PDF into a new document (intoDocumentId null) or adds its sections at the end of an existing one.
     * withImages: keep the pictures and diagrams in the PDF; pageSnapshots: also keep a picture of every page
     * (for drawings the PDF holds as lines rather than as pictures).
     */
    @Transactional
    public ImportResult importPdf(AuthUser me, MultipartFile file, Long intoDocumentId, DocumentRequest meta,
                                  boolean withImages, boolean pageSnapshots) {
        requireEditor(me);
        if (file == null || file.isEmpty()) throw ApiException.badRequest("Choose a PDF to upload");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest("The file could not be read");
        }
        PdfService.ParsedDocument parsed = pdf.readDocument(bytes, file.getOriginalFilename(), withImages, pageSnapshots);
        Document d;
        if (intoDocumentId == null) {
            d = new Document();
            d.setCreatedBy(me.userId());
            d.setSource(Source.PDF);
            String title = meta != null && meta.title() != null && !meta.title().isBlank() ? meta.title() : parsed.title();
            apply(d, new DocumentRequest(title, meta == null ? null : meta.productId(), meta == null ? null : meta.brandId(),
                    meta == null ? null : meta.workItemId(), meta == null ? null : meta.versionLabel(),
                    meta == null ? null : meta.summary(), null));
            documents.save(d);
        } else {
            d = load(me, intoDocumentId);
            touch(me, d);
        }
        int order = sections.maxSortOrder(d.getId());
        for (PdfService.ParsedSection ps : parsed.sections()) {
            DocumentSection s = new DocumentSection();
            s.setDocumentId(d.getId());
            s.setSortOrder(order += 10);
            s.setHeading(ps.heading());
            s.setContent(UserService.blank(ps.content()));
            sections.save(s);
            for (PdfService.ParsedImage img : ps.images()) {
                saveAsset(me, d.getId(), s.getId(), img.fileName(), img.contentType(), img.data(), img.caption());
            }
        }
        String what = file.getOriginalFilename() + ": " + parsed.sections().size() + " sections, " + parsed.images()
                + " images, " + parsed.pages() + " pages";
        history.record(me, HistoryService.DOCUMENT, d.getId(), "DOC" + d.getId(), intoDocumentId == null ? "CREATE" : "IMPORT",
                "PDF import", null, what);
        sections.flush();
        return new ImportResult(view(me, d), parsed.sections().size(), parsed.images(), parsed.pages());
    }

    // ------------------------------------------------------------------ helpers
    private DocumentAsset saveAsset(AuthUser me, Long documentId, Long sectionId, String name, String type, byte[] data, String caption) {
        DocumentAsset a = new DocumentAsset();
        a.setDocumentId(documentId);
        a.setSectionId(sectionId);
        a.setFileName(name.length() > 250 ? name.substring(name.length() - 250) : name);
        a.setContentType(type);
        a.setSizeBytes(data.length);
        a.setData(data);
        String cap = UserService.blank(caption);
        a.setCaption(cap != null && cap.length() > 300 ? cap.substring(0, 300) : cap);
        a.setCreatedBy(me.userId());
        return assets.save(a);
    }

    private Document load(AuthUser me, Long id) {
        Document d = documents.findWithAllById(id).orElseThrow(() -> ApiException.notFound("Document"));
        if (!visible(me, d)) throw ApiException.notFound("Document");
        return d;
    }

    private static boolean visible(AuthUser me, Document d) {
        return !me.isBrand() || (d.getBrand() != null && d.getBrand().getId().equals(me.brandId()));
    }

    private static void requireEditor(AuthUser me) {
        if (me.isBrand()) throw ApiException.forbidden("Brand logins can read documents but not change them");
    }

    private DocumentSection section(Document d, Long sectionId) {
        return sections.findById(sectionId).filter(s -> s.getDocumentId().equals(d.getId()))
                .orElseThrow(() -> ApiException.notFound("Section"));
    }

    private void touch(AuthUser me, Document d) {
        d.setUpdatedAt(LocalDateTime.now());
        d.setUpdatedBy(me.userId());
    }

    private void apply(Document d, DocumentRequest r) {
        if (r.title() == null || r.title().isBlank()) throw ApiException.badRequest("Enter the title");
        d.setTitle(r.title().trim());
        d.setProduct(r.productId() == null ? null : products.findById(r.productId()).orElseThrow(() -> ApiException.notFound("Product")));
        d.setBrand(r.brandId() == null ? null : brands.findById(r.brandId()).orElseThrow(() -> ApiException.notFound("Brand")));
        d.setWorkItem(r.workItemId() == null ? null : items.findById(r.workItemId()).orElseThrow(() -> ApiException.notFound("Item")));
        d.setVersionLabel(UserService.blank(r.versionLabel()));
        d.setSummary(UserService.blank(r.summary()));
    }

    private static String[] describe(Document d) {
        return new String[]{d.getTitle(), d.getProduct() == null ? null : d.getProduct().getName(),
                d.getBrand() == null ? null : d.getBrand().getName(), d.getWorkItem() == null ? null : d.getWorkItem().getCode(),
                d.getVersionLabel(), d.getSummary()};
    }

    private DocumentView view(AuthUser me, Document d) {
        List<AssetView> all = d.getId() == null ? List.of() : assets.infoByDocument(d.getId()).stream().map(AssetView::of).toList();
        List<SectionView> secs = new ArrayList<>();
        for (DocumentSection s : sections.findByDocumentIdOrderBySortOrderAscIdAsc(d.getId())) {
            secs.add(new SectionView(s.getId(), s.getSortOrder(), s.getHeading(), s.getContent(), s.getUpdatedAt(),
                    all.stream().filter(a -> s.getId().equals(a.sectionId())).toList()));
        }
        List<AssetView> loose = all.stream().filter(a -> a.sectionId() == null).toList();
        return new DocumentView(d.getId(), d.getTitle(), d.getProduct() == null ? null : d.getProduct().getId(),
                d.getProduct() == null ? null : d.getProduct().getName(), d.getBrand() == null ? null : d.getBrand().getId(),
                d.getBrand() == null ? null : d.getBrand().getName(), d.getWorkItem() == null ? null : d.getWorkItem().getId(),
                d.getWorkItem() == null ? null : d.getWorkItem().getCode(), d.getWorkItem() == null ? null : d.getWorkItem().getHeader(),
                d.getVersionLabel(), d.getSummary(), d.getSource(), d.getCreatedBy(), d.getCreatedAt(), d.getUpdatedBy(),
                d.getUpdatedAt(), d.getVersion(), secs, loose, !me.isBrand(), me.isAdmin());
    }

    static boolean same(Object a, Object b) {
        return Objects.equals(a, b);
    }
}
