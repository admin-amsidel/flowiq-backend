/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.ItemDtos.DraftImage;
import com.ianel.flowiq.dto.ItemDtos.ItemDraft;
import com.ianel.flowiq.dto.ItemDtos.ItemRequest;
import com.ianel.flowiq.entity.AppUser;
import com.ianel.flowiq.entity.Brand;
import com.ianel.flowiq.entity.ItemStatus;
import com.ianel.flowiq.entity.ItemType;
import com.ianel.flowiq.entity.Priority;
import com.ianel.flowiq.entity.Product;
import com.ianel.flowiq.entity.Source;
import com.ianel.flowiq.entity.WorkItem;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.AppUserRepository;
import com.ianel.flowiq.repository.BrandRepository;
import com.ianel.flowiq.repository.ProductRepository;
import com.ianel.flowiq.repository.WorkItemRepository;
import com.ianel.flowiq.security.AuthUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads uploaded PDFs; the PDF itself is never kept.
 * <ul>
 *   <li>{@link #readItem}: a request / bug / feature written with labels ("Header:", "Description:", "Test cases:"...)
 *       becomes a draft item for the person to check and save.</li>
 *   <li>{@link #readDocument}: a functionality document becomes sections (from its headings: larger or bold text,
 *       or numbered lines like "2.1 Login"), with the images and diagrams of each page.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PdfService {

    private static final int MAX_IMAGES = 200;
    private static final int MIN_IMAGE_SIDE = 48;
    private static final Pattern NUMBERED_HEADING = Pattern.compile("^(\\d+(\\.\\d+){0,3}\\.?|[IVX]+\\.|[A-Z]\\.)\\s+\\p{Lu}.*");
    private static final Pattern PAGE_NUMBER = Pattern.compile("^(page\\s*)?\\d+(\\s*(of|/)\\s*\\d+)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile("(\\d+(?:[.,]\\d+)?)");
    private static final Pattern ITEM_CODE = Pattern.compile("\\b(FT|RQ|BG|CH|ST)\\d+\\b", Pattern.CASE_INSENSITIVE);
    private static final List<DateTimeFormatter> DATES = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("d-M-uuuu"), DateTimeFormatter.ofPattern("d/M/uuuu"),
            DateTimeFormatter.ofPattern("d.M.uuuu"), DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH), DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.ENGLISH), DateTimeFormatter.ofPattern("d-MMM-uuuu", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("uuuu/M/d"));

    /** The labels a request PDF may use for each field (longest first when matching). */
    private static final Map<String, List<String>> LABELS = new LinkedHashMap<>();

    static {
        LABELS.put("header", List.of("header", "title", "subject", "heading", "item header"));
        LABELS.put("overview", List.of("overview", "summary", "brief"));
        LABELS.put("description", List.of("description", "detailed description", "details", "problem description",
                "requirement details"));
        LABELS.put("impactedAreas", List.of("impacted areas", "impacted area", "impact areas", "impact", "affected areas",
                "affected modules", "impacted modules"));
        LABELS.put("testCases", List.of("test cases", "test case", "testcases", "test scenarios", "acceptance criteria"));
        LABELS.put("branchDetails", List.of("branch details", "branch", "git branch", "branch name"));
        LABELS.put("product", List.of("product", "product name", "application"));
        LABELS.put("brand", List.of("brand", "brand name", "client", "customer"));
        LABELS.put("status", List.of("status"));
        LABELS.put("priority", List.of("priority", "severity"));
        LABELS.put("assignedTo", List.of("assigned to", "assignee", "owner"));
        LABELS.put("expectedStartDate", List.of("expected start date", "start date", "planned start", "planned start date"));
        LABELS.put("expectedEndDate", List.of("expected end date", "end date", "due date", "target date", "planned end",
                "planned end date"));
        LABELS.put("expectedEffortPd", List.of("expected effort in pd", "expected effort", "effort in pd", "effort", "estimate",
                "estimated effort"));
        LABELS.put("type", List.of("type", "item type", "category", "request type"));
        LABELS.put("feature", List.of("feature", "parent feature", "feature id"));
        // the code (BG12...) is always given by FLOWIQ, so an ID in the PDF is not used
        LABELS.put("ignore", List.of("id", "item id", "request id", "flowiq format"));
    }

    /**
     * Sections outside the format that are common in requests and bug reports. They are kept like any other extra
     * section (added to the description under their own heading); these few also end a Test Cases section, where
     * other "Label: value" lines (TC1: ...) stay part of the test cases.
     */
    private static final Set<String> KNOWN_EXTRAS = Set.of("steps to reproduce", "steps", "expected result", "expected results",
            "expected behaviour", "expected behavior", "expected", "actual result", "actual results", "actual behaviour",
            "actual behavior", "actual", "note", "notes", "remarks", "remark", "comments", "screenshots", "screenshot",
            "attachments", "environment", "root cause", "workaround", "references", "reference", "assumptions",
            "dependencies", "risks", "created by", "created date", "created on", "reported by", "reported on", "module",
            "browser", "version", "build", "device", "url",
            // the sections of the downloadable formats (TemplateService)
            "business need", "scope", "out of scope", "user story", "release version", "release date", "items included",
            "deployment notes", "rollback plan");

    /** The format's fields that hold text over several lines. */
    private static final Set<String> TEXT_FIELDS = Set.of("overview", "description", "impactedAreas", "testCases", "branchDetails");

    /** The most pictures (screenshots, diagrams) kept from one item PDF, and their total size. */
    private static final int MAX_ITEM_IMAGES = 20;
    private static final long MAX_ITEM_IMAGE_BYTES = 15L * 1024 * 1024;

    /** A section of an item PDF outside the format, kept under its own heading. */
    private static final class Extra {
        final String label;
        final StringBuilder text = new StringBuilder();

        Extra(String label) {
            this.label = label;
        }
    }

    private static final List<Map.Entry<String, String>> ALIASES = LABELS.entrySet().stream()
            .flatMap(e -> e.getValue().stream().map(a -> Map.entry(a, e.getKey())))
            .sorted(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getKey().length()).reversed())
            .toList();

    private final ProductRepository products;
    private final BrandRepository brands;
    private final AppUserRepository users;
    private final WorkItemRepository items;

    // ================================================================== work item from a PDF
    @Transactional(readOnly = true)
    public ItemDraft readItem(AuthUser me, byte[] pdf, ItemType requested, boolean evaluator) {
        String text;
        List<DraftImage> images = new ArrayList<>();
        ItemVisuals visuals;
        try (PDDocument doc = open(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            text = stripper.getText(doc);
            visuals = readItemImages(doc, images);
        } catch (IOException e) {
            throw ApiException.badRequest("The PDF could not be read: " + e.getMessage());
        }
        if (text == null || text.isBlank()) {
            throw ApiException.badRequest("No text found in the PDF (a scanned image?). Enter the details by hand.");
        }

        // the format's fields, and every other section kept in the order it comes
        Map<String, StringBuilder> fields = new LinkedHashMap<>();
        List<Extra> extras = new ArrayList<>();
        StringBuilder preamble = new StringBuilder();
        String current = null;
        Extra currentExtra = null;
        for (String raw : text.replace("\r", "").split("\n")) {
            String line = raw.strip();
            String[] label = label(line);
            // inside a text field (Description, Test Cases...), a "Something: ..." line is usually part of the text
            // ("TC1: ...", "One row per invoice: ..."); only a well-known section heading ends the field there
            String[] extra = label != null ? null : extraLabel(line);
            if (extra != null && current != null && TEXT_FIELDS.contains(current)
                    && !KNOWN_EXTRAS.contains(extra[0].toLowerCase(Locale.ROOT))) {
                extra = null;
            }
            if (label != null) {
                current = label[0];
                currentExtra = null;
                StringBuilder sb = fields.computeIfAbsent(current, k -> new StringBuilder());
                if (!label[1].isEmpty()) sb.append(sb.isEmpty() ? "" : "\n").append(label[1]);
            } else if (extra != null) {
                current = null;
                currentExtra = new Extra(extra[0]);
                extras.add(currentExtra);
                if (!extra[1].isEmpty()) currentExtra.text.append(extra[1]);
            } else if (currentExtra != null) {
                StringBuilder sb = currentExtra.text;
                if (!line.isEmpty() || !sb.isEmpty()) sb.append(sb.isEmpty() ? "" : "\n").append(line);
            } else if (current != null) {
                StringBuilder sb = fields.get(current);
                if (!line.isEmpty() || !sb.isEmpty()) sb.append(sb.isEmpty() ? "" : "\n").append(line);
            } else if (!line.isEmpty()) {
                preamble.append(preamble.isEmpty() ? "" : "\n").append(line);
            }
        }
        List<String> notes = new ArrayList<>();
        Map<String, String> v = new HashMap<>();
        fields.forEach((k, sb) -> v.put(k, sb.toString().strip()));
        int labelled = (int) fields.keySet().stream().filter(k -> !k.equals("ignore")).count();

        // the format is mandatory: at least the header must be labelled
        String header = blank(v.get("header"));
        if (header == null) {
            throw ApiException.badRequest("This PDF does not follow the FLOWIQ format: it needs a line starting with \"Header:\""
                    + " (the item's title). Then, one per line: Overview:, Description:, Impacted Areas:, Test Cases:, Product:,"
                    + " Priority: ... See the sample PDFs (pdf-templates).");
        }
        if (header.length() > 250) header = header.substring(0, 250);

        // the description, then everything outside the format under its own heading, in the order of the PDF
        StringBuilder description = new StringBuilder();
        String pre = preamble.toString().strip();
        if (!pre.isEmpty()) description.append(pre);
        String desc = blank(v.get("description"));
        if (desc != null) description.append(description.isEmpty() ? "" : "\n\n").append(desc);
        List<String> kept = new ArrayList<>();
        for (Extra e : extras) {
            String body = e.text.toString().strip();
            if (body.isEmpty()) continue;
            description.append(description.isEmpty() ? "" : "\n\n")
                    .append(body.contains("\n") ? e.label + ":\n" + body : e.label + ": " + body);
            kept.add(e.label);
        }
        if (!kept.isEmpty()) {
            notes.add("Sections outside the format were added to the description: " + String.join(", ", kept));
        }
        if (!images.isEmpty()) {
            int drawn = visuals.drawings();
            notes.add(images.size() + " picture" + (images.size() == 1 ? "" : "s") + " from the PDF will be attached to the item as"
                    + " files when you save" + (drawn == 0 ? "" : " (" + drawn + " of them diagram" + (drawn == 1 ? "" : "s")
                    + " drawn with shapes or charts, taken as a picture of that part of the page)"));
        }
        if (visuals.skipped() > 0) {
            notes.add(visuals.skipped() + " more picture" + (visuals.skipped() == 1 ? " was" : "s were") + " left out (at most "
                    + MAX_ITEM_IMAGES + " pictures, 15 MB in all); upload them on the Files tab");
        }
        if (visuals.unreadable() > 0) {
            notes.add(visuals.unreadable() + " picture" + (visuals.unreadable() == 1 ? " is" : "s are") + " in a format FLOWIQ"
                    + " cannot read; upload " + (visuals.unreadable() == 1 ? "it" : "them") + " on the Files tab");
        }

        ItemType type = requested;
        String typeText = v.get("type");
        if (typeText != null) {
            ItemType t = type(typeText);
            if (t != null) type = t;
            else notes.add("Type \"" + typeText + "\" not recognised");
        }
        Long productId = resolveProduct(v.get("product"), notes);
        Long brandId = me.isBrand() ? me.brandId() : resolveBrand(v.get("brand"), notes);
        Long featureId = resolveFeature(v.get("feature"), notes);
        Priority priority = priority(v.get("priority"), notes);

        ItemStatus status = null;
        Long assignee = null;
        LocalDate start = null;
        LocalDate end = null;
        BigDecimal effort = null;
        String branch = null;
        if (evaluator) {
            if (v.get("status") != null) {
                status = ItemStatus.parse(v.get("status"));
                if (status == null) notes.add("Status \"" + v.get("status") + "\" not recognised");
            }
            assignee = resolveUser(v.get("assignedTo"), notes);
            start = date(v.get("expectedStartDate"), "start date", notes);
            end = date(v.get("expectedEndDate"), "end date", notes);
            effort = effort(v.get("expectedEffortPd"), notes);
            branch = blank(v.get("branchDetails"));
        } else if (v.keySet().stream().anyMatch(k -> Set.of("status", "assignedTo", "expectedStartDate", "expectedEndDate",
                "expectedEffortPd", "branchDetails").contains(k))) {
            notes.add("Status, assignee, dates, effort and branch details are set by the IANEL team, so they were left out");
        }
        ItemRequest draft = new ItemRequest(type, header, blank(v.get("overview")), blank(description.toString()),
                blank(v.get("impactedAreas")), blank(v.get("testCases")), branch, null, productId, brandId, featureId, status,
                priority, assignee, start, end, effort, Source.PDF, null, null);
        String shown = text.length() > 20000 ? text.substring(0, 20000) + " ..." : text;
        return new ItemDraft(draft, notes, labelled, shown, kept, images);
    }

    /**
     * A section heading outside the format: "Some label: value" (or the label alone with a colon), or a short line in
     * CAPITALS such as "STEPS TO REPRODUCE". The label is letters only (so "TC1:" or a time "10:30" is not one), up to
     * six words. Returns {label as people read it, value on the same line}.
     */
    static String[] extraLabel(String line) {
        if (line.isEmpty() || line.length() > 2000) return null;
        String plain = line.replaceFirst("^(\\d+[.)]|[-*•])\\s*", "");
        String label;
        String rest;
        int colon = plain.indexOf(':');
        if (colon > 0) {
            label = plain.substring(0, colon).strip();
            rest = plain.substring(colon + 1).strip();
            if (rest.startsWith("//")) return null; // a web address, not a label
        } else if (plain.length() >= 3 && plain.length() <= 40 && plain.matches("[\\p{Lu} /&'()-]+") && plain.matches(".*\\p{Lu}{2}.*")) {
            label = plain;
            rest = "";
        } else {
            return null;
        }
        if (label.length() < 2 || label.length() > 40 || !label.matches("\\p{L}[\\p{L} /&'()-]*") || label.split("\\s+").length > 6) {
            return null;
        }
        // "STEPS TO REPRODUCE" -> "Steps to reproduce"; "Expected Result" stays as written
        if (label.equals(label.toUpperCase(Locale.ROOT))) {
            String lower = label.toLowerCase(Locale.ROOT);
            label = Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
        }
        return new String[]{label, rest};
    }

    /** What was taken from an item PDF's pages: how many drawings, and what was left out or could not be read. */
    private record ItemVisuals(int drawings, int skipped, int unreadable) {
    }

    /**
     * The pictures and drawings of an item PDF, in page order, as PNG: screenshots and photos as they are, diagrams
     * drawn with shapes or charts rendered as pictures.
     */
    private ItemVisuals readItemImages(PDDocument doc, List<DraftImage> out) {
        int skipped = 0;
        int unreadable = 0;
        int drawingsTaken = 0;
        long total = 0;
        PDFRenderer renderer = new PDFRenderer(doc);
        Map<COSBase, Boolean> seen = new IdentityHashMap<>();
        for (int p = 1; p <= doc.getNumberOfPages(); p++) {
            PageVisuals page = visuals(doc, renderer, p - 1, seen);
            unreadable += page.unreadable();
            int pictures = 0;
            int drawings = 0;
            for (Visual v : page.visuals()) {
                if (out.size() >= MAX_ITEM_IMAGES || total + v.png().length > MAX_ITEM_IMAGE_BYTES) {
                    skipped++;
                    continue;
                }
                total += v.png().length;
                int n = v.drawing() ? ++drawings : ++pictures;
                String what = v.drawing() ? "diagram" : "picture";
                if (v.drawing()) drawingsTaken++;
                out.add(new DraftImage("pdf-page-" + p + "-" + what + "-" + n + ".png", "image/png",
                        java.util.Base64.getEncoder().encodeToString(v.png()), "From the PDF: page " + p + ", " + what + " " + n));
            }
        }
        return new ItemVisuals(drawingsTaken, skipped, unreadable);
    }

    /** {field, value} when the line starts with a known label followed by ":" or "-" (or is the label alone). */
    static String[] label(String line) {
        if (line.isEmpty() || line.length() > 2000) return null;
        String plain = line.replaceFirst("^(\\d+[.)]|[-*•])\\s*", "");
        String lower = plain.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> a : ALIASES) {
            if (!lower.startsWith(a.getKey())) continue;
            String rest = plain.substring(a.getKey().length()).strip();
            rest = rest.replaceFirst("^\\([^)]*\\)\\s*", "");
            if (rest.isEmpty()) return new String[]{a.getValue(), ""};
            char c = rest.charAt(0);
            if (c == ':' || c == '-' || c == '–' || c == '=') return new String[]{a.getValue(), rest.substring(1).strip()};
        }
        return null;
    }

    private Long resolveProduct(String s, List<String> notes) {
        if (blank(s) == null) return null;
        String k = s.strip();
        for (Product p : products.findAll()) {
            if (p.getCode().equalsIgnoreCase(k) || p.getName().equalsIgnoreCase(k)) return p.getId();
        }
        notes.add("Product \"" + k + "\" not found");
        return null;
    }

    private Long resolveBrand(String s, List<String> notes) {
        if (blank(s) == null) return null;
        String k = s.strip();
        for (Brand b : brands.findAll()) {
            if (b.getCode().equalsIgnoreCase(k) || b.getName().equalsIgnoreCase(k)) return b.getId();
        }
        notes.add("Brand \"" + k + "\" not found");
        return null;
    }

    private Long resolveUser(String s, List<String> notes) {
        if (blank(s) == null) return null;
        String k = s.strip();
        for (AppUser u : users.findAll()) {
            if (u.getRole().internal() && u.isActive() && (u.getUserId().equalsIgnoreCase(k) || u.getName().equalsIgnoreCase(k))) {
                return u.getId();
            }
        }
        notes.add("Assignee \"" + k + "\" not found");
        return null;
    }

    private Long resolveFeature(String s, List<String> notes) {
        if (blank(s) == null) return null;
        Matcher m = ITEM_CODE.matcher(s);
        if (m.find()) {
            WorkItem w = items.findByCodeIgnoreCase(m.group()).orElse(null);
            if (w != null && w.getItemType() == ItemType.FEATURE) return w.getId();
        }
        notes.add("Feature \"" + s.strip() + "\" not found (use its code, e.g. FT3)");
        return null;
    }

    static ItemType type(String s) {
        String k = s.strip().toUpperCase(Locale.ROOT);
        for (ItemType t : ItemType.values()) {
            if (k.equals(t.name()) || k.equals(t.prefix()) || k.startsWith(t.label().toUpperCase(Locale.ROOT))
                    || k.startsWith(t.name())) return t;
        }
        if (k.contains("BUG") || k.contains("DEFECT") || k.contains("ISSUE")) return ItemType.BUG;
        if (k.contains("REQUIRE") || k.contains("SERVICE REQUEST") || k.contains("CHANGE REQUEST")) return ItemType.REQUIREMENT;
        if (k.contains("RELEASE")) return ItemType.RELEASE;
        if (k.contains("STORY")) return ItemType.STORY;
        if (k.contains("FEATURE")) return ItemType.FEATURE;
        return null;
    }

    private static Priority priority(String s, List<String> notes) {
        if (blank(s) == null) return null;
        String k = s.strip().toUpperCase(Locale.ROOT);
        if (k.startsWith("CRIT") || k.startsWith("BLOCK") || k.startsWith("URGENT") || k.equals("P1")) return Priority.CRITICAL;
        if (k.startsWith("HIGH") || k.startsWith("MAJOR") || k.equals("P2")) return Priority.HIGH;
        if (k.startsWith("MED") || k.startsWith("NORMAL") || k.equals("P3")) return Priority.MEDIUM;
        if (k.startsWith("LOW") || k.startsWith("MINOR") || k.startsWith("TRIVIAL") || k.equals("P4")) return Priority.LOW;
        notes.add("Priority \"" + s.strip() + "\" not recognised");
        return null;
    }

    static LocalDate date(String s, String what, List<String> notes) {
        if (blank(s) == null) return null;
        String k = s.strip().replaceAll("(\\d)(st|nd|rd|th)\\b", "$1");
        k = k.lines().findFirst().orElse("").strip();
        for (DateTimeFormatter f : DATES) {
            try {
                return LocalDate.parse(k, f);
            } catch (DateTimeParseException ignored) {
                // next format
            }
        }
        notes.add("Expected " + what + " \"" + s.strip() + "\" not understood (use e.g. 2026-12-31 or 31/12/2026)");
        return null;
    }

    private static BigDecimal effort(String s, List<String> notes) {
        if (blank(s) == null) return null;
        Matcher m = NUMBER.matcher(s);
        if (m.find()) return new BigDecimal(m.group(1).replace(',', '.'));
        notes.add("Effort \"" + s.strip() + "\" not understood (person-days, e.g. 3.5)");
        return null;
    }

    // ================================================================== functionality document from a PDF
    public record ParsedImage(String fileName, String contentType, byte[] data, String caption) {
    }

    public record ParsedSection(String heading, String content, List<ParsedImage> images) {
    }

    public record ParsedDocument(String title, List<ParsedSection> sections, int pages, int images) {
    }

    /** A line of text: y is its baseline, measured from the top of its page. */
    private record Line(String text, float size, boolean bold, int page, float y) {
    }

    /** Collects the text line by line with each line's largest font size, whether it is mostly bold, and where it is. */
    private static final class LineCollector extends PDFTextStripper {
        final List<Line> lines = new ArrayList<>();
        private final StringBuilder text = new StringBuilder();
        private float size;
        private float y;
        private int chars;
        private int boldChars;

        LineCollector() {
            setSortByPosition(true);
        }

        @Override
        protected void writeString(String s, List<TextPosition> positions) {
            text.append(s);
            if (chars == 0 && !positions.isEmpty()) y = positions.get(0).getYDirAdj();
            for (TextPosition tp : positions) {
                size = Math.max(size, tp.getFontSizeInPt());
                chars++;
                String font = tp.getFont() == null ? null : tp.getFont().getName();
                if (font != null && font.toLowerCase(Locale.ROOT).contains("bold")) boldChars++;
            }
        }

        @Override
        protected void writeWordSeparator() {
            text.append(' ');
        }

        @Override
        protected void writeLineSeparator() {
            flush();
        }

        @Override
        protected void endPage(PDPage page) {
            flush();
        }

        private void flush() {
            String t = text.toString().strip();
            if (!t.isEmpty()) lines.add(new Line(t, size, chars > 0 && boldChars * 2 >= chars, getCurrentPageNo(), y));
            text.setLength(0);
            size = 0;
            y = 0;
            chars = 0;
            boldChars = 0;
        }
    }

    public ParsedDocument readDocument(byte[] pdf, String fileName, boolean withImages, boolean pageSnapshots) {
        try (PDDocument doc = open(pdf)) {
            LineCollector c = new LineCollector();
            c.getText(doc);
            List<Line> lines = c.lines.stream().filter(l -> !PAGE_NUMBER.matcher(l.text()).matches()).toList();
            int pages = doc.getNumberOfPages();

            float body = bodySize(lines);
            String title = null;
            int titleIndex = -1;
            float biggest = 0;
            for (int i = 0; i < lines.size() && lines.get(i).page() == 1; i++) {
                if (lines.get(i).size() > biggest + 0.1f && lines.get(i).text().length() <= 200) {
                    biggest = lines.get(i).size();
                    titleIndex = i;
                }
            }
            if (titleIndex >= 0 && biggest >= body * 1.15f) title = lines.get(titleIndex).text();
            if (title == null) title = fileName == null ? "Imported document" : fileName.replaceFirst("(?i)\\.pdf$", "");

            // sections from the headings
            List<String> headings = new ArrayList<>();
            List<List<Line>> bodies = new ArrayList<>();
            List<Integer> firstPage = new ArrayList<>();
            List<Float> firstY = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) {
                if (i == titleIndex) continue;
                Line l = lines.get(i);
                if (heading(l, body)) {
                    int last = headings.size() - 1;
                    boolean wrapped = last >= 0 && bodies.get(last).isEmpty() && i > 0 && i - 1 != titleIndex
                            && heading(lines.get(i - 1), body) && Math.abs(lines.get(i - 1).size() - l.size()) < 0.2f
                            && headings.get(last).length() + l.text().length() < 200 && !NUMBERED_HEADING.matcher(l.text()).matches();
                    if (wrapped) {
                        headings.set(last, headings.get(last) + " " + l.text());
                    } else {
                        headings.add(l.text());
                        bodies.add(new ArrayList<>());
                        firstPage.add(l.page());
                        firstY.add(l.y());
                    }
                } else {
                    if (headings.isEmpty()) {
                        headings.add("Introduction");
                        bodies.add(new ArrayList<>());
                        firstPage.add(l.page());
                        firstY.add(0f);
                    }
                    bodies.get(bodies.size() - 1).add(l);
                }
            }
            if (headings.isEmpty()) {
                headings.add("Content");
                bodies.add(new ArrayList<>());
                firstPage.add(1);
                firstY.add(0f);
            }

            // a page snapshot belongs to the section with most lines on that page, else the one running at that page
            int[] pageSection = new int[pages + 1];
            for (int p = 1; p <= pages; p++) {
                int best = -1;
                int bestCount = 0;
                int running = 0;
                for (int s = 0; s < headings.size(); s++) {
                    if (firstPage.get(s) <= p) running = s;
                    final int page = p;
                    int count = (int) bodies.get(s).stream().filter(l -> l.page() == page).count();
                    if (count > bestCount) {
                        bestCount = count;
                        best = s;
                    }
                }
                pageSection[p] = best >= 0 ? best : running;
            }

            List<List<ParsedImage>> images = new ArrayList<>();
            headings.forEach(h -> images.add(new ArrayList<>()));
            int imageCount = 0;
            if (withImages) {
                // pictures, and drawings (shapes, charts) rendered as pictures; each goes to the section whose
                // heading is the last one above it on the page (or before)
                PDFRenderer renderer = new PDFRenderer(doc);
                Map<COSBase, Boolean> seen = new IdentityHashMap<>();
                for (int p = 1; p <= pages && imageCount < MAX_IMAGES; p++) {
                    int pictures = 0;
                    int drawings = 0;
                    for (Visual v : visuals(doc, renderer, p - 1, seen).visuals()) {
                        if (imageCount >= MAX_IMAGES) break;
                        int n = v.drawing() ? ++drawings : ++pictures;
                        String what = v.drawing() ? "diagram" : "image";
                        images.get(sectionAt(firstPage, firstY, p, v.top())).add(new ParsedImage(
                                "page-" + p + "-" + what + "-" + n + ".png", "image/png", v.png(), "Page " + p + ", " + what + " " + n));
                        imageCount++;
                    }
                }
            }
            if (pageSnapshots) {
                PDFRenderer renderer = new PDFRenderer(doc);
                for (int p = 1; p <= pages && imageCount < MAX_IMAGES; p++) {
                    BufferedImage bi = renderer.renderImageWithDPI(p - 1, 110, ImageType.RGB);
                    images.get(pageSection[p]).add(new ParsedImage("page-" + p + ".png", "image/png", png(bi), "Page " + p));
                    imageCount++;
                }
            }

            List<ParsedSection> sections = new ArrayList<>();
            for (int s = 0; s < headings.size(); s++) {
                String h = headings.get(s);
                sections.add(new ParsedSection(h.length() > 300 ? h.substring(0, 300) : h, reflow(bodies.get(s)), images.get(s)));
            }
            return new ParsedDocument(title.length() > 250 ? title.substring(0, 250) : title, sections, pages, imageCount);
        } catch (IOException e) {
            throw ApiException.badRequest("The PDF could not be read: " + e.getMessage());
        }
    }

    /** The last section that starts before (page, y), y measured from the top of the page; the first one otherwise. */
    private static int sectionAt(List<Integer> firstPage, List<Float> firstY, int page, float y) {
        int found = 0;
        for (int s = 0; s < firstPage.size(); s++) {
            if (firstPage.get(s) < page || (firstPage.get(s) == page && firstY.get(s) <= y + 2)) found = s;
        }
        return found;
    }

    // ================================================================== pictures and drawings of a page

    /** A picture or a drawing taken from a page, as PNG; top: its upper edge, from the top of the page. */
    private record Visual(byte[] png, float top, boolean drawing) {
    }

    /** What a page gave: its pictures and drawings (top to bottom), and how many pictures could not be read. */
    private record PageVisuals(List<Visual> visuals, int unreadable) {
    }

    /** A picture the page draws (a stored picture or one inline in the page), with its upper edge. */
    private record Picture(PDImage image, float top) {
    }

    /**
     * Follows everything a page draws. Pictures (stored or inline in the page) are collected with their place; a
     * picture repeated on later pages (a logo in the header) is taken once. The outlines of the shapes the page fills
     * or frames are collected too: diagrams drawn with shapes, SmartArt, charts, Visio or draw.io are not pictures
     * inside a PDF but lines and filled areas, so they are found from these and later rendered as pictures.
     * Coordinates are the page's own (points, from its lower left corner).
     */
    private static final class PageScanner extends PDFGraphicsStreamEngine {
        final List<Picture> pictures = new ArrayList<>();
        /** Shapes with an area (filled, or a framed box). */
        final List<Rectangle2D> shapes = new ArrayList<>();
        /** Lines without area (connectors, arrows' shafts, axes): they join the shapes they touch. */
        final List<Rectangle2D> lines = new ArrayList<>();
        private final Map<COSBase, Boolean> seen;
        private final PDRectangle box;
        /** The pieces of the path being built: each move-to or rectangle starts one, measured on its own. */
        private final List<Rectangle2D> pieces = new ArrayList<>();
        private Rectangle2D piece;
        private final Point2D current = new Point2D.Float();

        PageScanner(PDPage page, Map<COSBase, Boolean> seen) {
            super(page);
            this.seen = seen;
            this.box = page.getCropBox();
        }

        void scan() throws IOException {
            processPage(getPage());
        }

        @Override
        public void drawImage(PDImage image) {
            if (image instanceof PDImageXObject x && seen.put(x.getCOSObject(), Boolean.TRUE) != null) return;
            Matrix m = getGraphicsState().getCurrentTransformationMatrix();
            pictures.add(new Picture(image, box.getUpperRightY() - (m.getTranslateY() + Math.max(0, m.getScalingFactorY()))));
        }

        private void add(double x, double y) {
            if (piece == null) {
                piece = new Rectangle2D.Double(x, y, 0, 0);
                pieces.add(piece);
            } else {
                piece.add(x, y);
            }
        }

        @Override
        public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
            piece = null;
            add(p0.getX(), p0.getY());
            add(p1.getX(), p1.getY());
            add(p2.getX(), p2.getY());
            add(p3.getX(), p3.getY());
            current.setLocation(p0);
        }

        @Override
        public void moveTo(float x, float y) {
            piece = null;
            add(x, y);
            current.setLocation(x, y);
        }

        @Override
        public void lineTo(float x, float y) {
            add(x, y);
            current.setLocation(x, y);
        }

        @Override
        public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
            add(x1, y1);
            add(x2, y2);
            add(x3, y3);
            current.setLocation(x3, y3);
        }

        @Override
        public Point2D getCurrentPoint() {
            return current;
        }

        @Override
        public void closePath() {
            // the outline already holds every point
        }

        @Override
        public void endPath() {
            pieces.clear(); // a clipping path, not drawn
            piece = null;
        }

        @Override
        public void clip(int windingRule) {
            // only what is drawn counts
        }

        @Override
        public void strokePath() {
            keep(false);
        }

        @Override
        public void fillPath(int windingRule) {
            keep(true);
        }

        @Override
        public void fillAndStrokePath(int windingRule) {
            keep(false);
        }

        @Override
        public void shadingFill(COSName shadingName) {
            // gradients fill an area already outlined by a clip; nothing to measure here
        }

        /**
         * A path was painted: each of its pieces is a shape (it has an area) or a line (a table border, an underline,
         * a connector). Measured piece by piece, so a table drawn as one path of many borders stays lines.
         */
        private void keep(boolean fillOnly) {
            List<Rectangle2D> painted = new ArrayList<>(pieces);
            pieces.clear();
            piece = null;
            if (painted.isEmpty() || (fillOnly && white())) return;    // white on white is not seen
            double pageArea = box.getWidth() * box.getHeight();
            for (Rectangle2D r : painted) {
                if (r.getWidth() * r.getHeight() > 0.8 * pageArea) continue; // the page's own background
                if (r.getWidth() >= 4 && r.getHeight() >= 4) shapes.add(r);
                else lines.add(r);
            }
        }

        private boolean white() {
            try {
                return (getGraphicsState().getNonStrokingColor().toRGB() & 0xFFFFFF) == 0xFFFFFF;
            } catch (IOException | RuntimeException e) {
                return false;
            }
        }

        /**
         * The drawings of the page: shapes that touch or nearly touch are one drawing, lines touching a drawing join it
         * (connectors, axes). Lines alone (a table's borders) are not a drawing; nor is anything smaller than a stamp.
         */
        List<Rectangle2D> drawings() {
            List<Rectangle2D> groups = new ArrayList<>();
            for (Rectangle2D s : shapes) groups.add((Rectangle2D) s.clone());
            merge(groups, 12);
            for (int pass = 0; pass < 2; pass++) {
                for (Rectangle2D l : lines) {
                    for (Rectangle2D g : groups) {
                        if (near(g, l, 6)) g.add(l);
                    }
                }
                merge(groups, 12);
            }
            groups.removeIf(g -> g.getWidth() < 48 || g.getHeight() < 24);
            groups.sort(Comparator.comparingDouble(g -> -g.getMaxY()));
            return groups.size() > 10 ? groups.subList(0, 10) : groups;
        }

        /** Its upper edge, from the top of the page. */
        float top(Rectangle2D r) {
            return (float) (box.getUpperRightY() - r.getMaxY());
        }

        private static void merge(List<Rectangle2D> groups, double gap) {
            boolean merged = true;
            while (merged) {
                merged = false;
                outer:
                for (int i = 0; i < groups.size(); i++) {
                    for (int j = i + 1; j < groups.size(); j++) {
                        if (near(groups.get(i), groups.get(j), gap)) {
                            groups.get(i).add(groups.get(j));
                            groups.remove(j);
                            merged = true;
                            break outer;
                        }
                    }
                }
            }
        }

        private static boolean near(Rectangle2D a, Rectangle2D b, double gap) {
            return a.getMinX() - gap <= b.getMaxX() && b.getMinX() - gap <= a.getMaxX()
                    && a.getMinY() - gap <= b.getMaxY() && b.getMinY() - gap <= a.getMaxY();
        }
    }

    /**
     * The pictures and drawings of one page, top to bottom: pictures as they are stored, drawings (shapes, charts,
     * SmartArt) rendered at 150 dpi and cut out with a small margin. seen: pictures already taken from earlier pages.
     */
    private PageVisuals visuals(PDDocument doc, PDFRenderer renderer, int pageIndex, Map<COSBase, Boolean> seen) {
        PDPage page = doc.getPage(pageIndex);
        PageScanner scanner = new PageScanner(page, seen);
        try {
            scanner.scan();
        } catch (IOException | RuntimeException e) {
            log.debug("Could not follow page {}: {}", pageIndex + 1, e.getMessage());
            return new PageVisuals(List.of(), 0);
        }
        List<Visual> out = new ArrayList<>();
        int unreadable = 0;
        for (Picture p : scanner.pictures) {
            if (p.image().getWidth() < MIN_IMAGE_SIDE || p.image().getHeight() < MIN_IMAGE_SIDE) continue;
            try {
                BufferedImage bi = p.image().getImage();
                if (bi == null) {
                    unreadable++;
                    continue;
                }
                out.add(new Visual(png(bi), p.top(), false));
            } catch (IOException | RuntimeException e) {
                unreadable++;
                log.debug("Could not read a picture on page {}: {}", pageIndex + 1, e.getMessage());
            }
        }
        List<Rectangle2D> drawings = scanner.drawings();
        if (!drawings.isEmpty()) {
            try {
                float dpi = 150;
                double scale = dpi / 72.0;
                PDRectangle box = page.getCropBox();
                BufferedImage whole = renderer.renderImageWithDPI(pageIndex, dpi, ImageType.RGB);
                for (Rectangle2D d : drawings) {
                    double pad = 8;
                    int x = (int) Math.max(0, Math.floor((d.getMinX() - pad - box.getLowerLeftX()) * scale));
                    int y = (int) Math.max(0, Math.floor((box.getUpperRightY() - d.getMaxY() - pad) * scale));
                    int w = (int) Math.min(whole.getWidth() - x, Math.ceil((d.getWidth() + 2 * pad) * scale));
                    int h = (int) Math.min(whole.getHeight() - y, Math.ceil((d.getHeight() + 2 * pad) * scale));
                    if (w <= 0 || h <= 0) continue;
                    BufferedImage cut = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                    cut.getGraphics().drawImage(whole.getSubimage(x, y, w, h), 0, 0, null);
                    out.add(new Visual(png(cut), scanner.top(d), true));
                }
            } catch (IOException | RuntimeException e) {
                log.debug("Could not draw the diagrams of page {}: {}", pageIndex + 1, e.getMessage());
            }
        }
        out.sort(Comparator.comparingDouble(Visual::top));
        return new PageVisuals(out, unreadable);
    }

    private static boolean heading(Line l, float body) {
        String t = l.text();
        if (t.length() > 150 || t.length() < 2) return false;
        if (!t.matches(".*\\p{L}.*")) return false;
        boolean sentence = t.endsWith(".") || t.endsWith(",") || t.endsWith(";");
        int words = t.split("\\s+").length;
        if (l.size() >= body * 1.18f && !sentence) return true;
        boolean numbered = NUMBERED_HEADING.matcher(t).matches() && words <= 12 && !sentence;
        if (numbered && (l.bold() || l.size() >= body * 1.05f)) return true;
        return l.bold() && l.size() >= body - 0.2f && words <= 10 && !sentence && Character.isUpperCase(t.codePointAt(0))
                && !t.endsWith(":");
    }

    /** The commonest font size, weighted by text length: the body text. */
    private static float bodySize(List<Line> lines) {
        Map<Integer, Integer> weight = new HashMap<>();
        for (Line l : lines) weight.merge(Math.round(l.size() * 2), l.text().length(), Integer::sum);
        return weight.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey() / 2f).orElse(10f);
    }

    /** Joins lines that were only wrapped by the page width; keeps list items and paragraphs apart. */
    private static String reflow(List<Line> lines) {
        StringBuilder sb = new StringBuilder();
        String prev = null;
        for (Line l : lines) {
            String t = l.text();
            if (prev == null) {
                sb.append(t);
            } else {
                boolean listItem = t.matches("^([-*•▪●–]|\\d+[.)]|[a-z][.)])\\s+.*");
                boolean prevEnds = prev.matches(".*[.:;!?]$");
                boolean continues = !listItem && !prevEnds && !t.isEmpty() && Character.isLowerCase(t.codePointAt(0));
                sb.append(continues ? " " : "\n").append(t);
            }
            prev = t;
        }
        return sb.toString();
    }

    private static PDDocument open(byte[] pdf) throws IOException {
        if (pdf == null || pdf.length < 5 || pdf[0] != '%' || pdf[1] != 'P' || pdf[2] != 'D' || pdf[3] != 'F') {
            throw ApiException.badRequest("This is not a PDF file");
        }
        try {
            return Loader.loadPDF(pdf);
        } catch (InvalidPasswordException e) {
            throw ApiException.badRequest("The PDF is password protected. Remove the password and upload it again.");
        }
    }

    static byte[] png(BufferedImage bi) throws IOException {
        BufferedImage rgb = bi;
        if (bi.getType() == BufferedImage.TYPE_CUSTOM || bi.getColorModel().getNumComponents() > 4) {
            rgb = new BufferedImage(bi.getWidth(), bi.getHeight(), BufferedImage.TYPE_INT_ARGB);
            rgb.getGraphics().drawImage(bi, 0, 0, null);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(rgb, "png", out);
        return out.toByteArray();
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
