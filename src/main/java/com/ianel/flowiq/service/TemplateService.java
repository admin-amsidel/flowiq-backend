/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.entity.ItemType;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The FLOWIQ format of a work-item PDF, per category, to download: a Word file to fill in (then "Save as PDF") and the
 * same as a PDF. Each has the format's fields with grey hints, plus the sections that suit the category (a bug's
 * steps to reproduce, a story's user story, a release's rollback plan...), which the importer adds to the description.
 * The team-only fields (status, assignee, dates, effort, branch) are in it only for people who may set them.
 * The first line ("FLOWIQ FORMAT: ...") is skipped by the importer.
 */
@Service
public class TemplateService {

    /** One line of the format: its label, a hint of what to write, whether the text goes on the lines below. */
    record Field(String label, String hint, boolean block) {
        static Field line(String label, String hint) {
            return new Field(label, hint, false);
        }

        static Field block(String label, String hint) {
            return new Field(label, hint, true);
        }
    }

    /** The fields of the format for this category, in order. */
    List<Field> fields(ItemType type, boolean team) {
        List<Field> f = new ArrayList<>();
        f.add(Field.line("Type", type.label()));
        f.add(Field.line("Header", switch (type) {
            case BUG -> "A short title of the problem, e.g. Invoice PDF shows the wrong GST total";
            case REQUIREMENT -> "A short title of what is needed, e.g. Export monthly invoices to Excel";
            case FEATURE -> "The feature's name, e.g. Single sign-on with Microsoft";
            case STORY -> "A short title, e.g. Customer downloads monthly statements";
            case RELEASE -> "The release, e.g. Ledgiq 2.4 - December release";
        }));
        f.add(Field.line("Product", "The product's name or code as in FLOWIQ, e.g. Ledgiq"));
        f.add(Field.line("Brand", "The brand's name or code, e.g. ACME (brand logins: always your own)"));
        f.add(Field.line("Priority", "One of: Low / Medium / High / Critical"));
        if (type != ItemType.FEATURE) f.add(Field.line("Feature", "The ID of the feature it belongs to, FT and its number (or leave empty)"));
        f.add(Field.block("Overview", "One or two lines: what and why."));
        f.add(Field.block("Description", switch (type) {
            case BUG -> "What goes wrong, where and when.";
            case REQUIREMENT -> "What is needed, with the business rules.";
            case FEATURE -> "How the feature works, screen by screen.";
            case STORY -> "The details of the story.";
            case RELEASE -> "What this release is about.";
        }));
        f.add(Field.block("Impacted Areas", "Modules, screens, reports, APIs."));
        f.add(Field.block("Test Cases", "One per line, e.g.\nTC1: ... - expected ...\nTC2: ... - expected ..."));
        // the category's own sections: kept by the importer, added to the description under their heading
        switch (type) {
            case BUG -> {
                f.add(Field.block("Steps to Reproduce", "1. ...\n2. ...\n3. ..."));
                f.add(Field.block("Expected Result", "What should happen."));
                f.add(Field.block("Actual Result", "What happens instead."));
                f.add(Field.block("Environment", "Browser / device / version, e.g. Chrome 131, Windows 11, Ledgiq 2.3"));
                f.add(Field.block("Screenshots", "Paste screenshots here - they are attached to the item as files."));
            }
            case REQUIREMENT -> f.add(Field.block("Business Need", "Why it is needed and who asked for it."));
            case FEATURE -> {
                f.add(Field.block("Scope", "What is in."));
                f.add(Field.block("Out of Scope", "What is not."));
            }
            case STORY -> f.add(Field.block("User Story", "As a <who>, I want <what>, so that <why>."));
            case RELEASE -> {
                f.add(Field.block("Release Version", "e.g. 2.4.0"));
                f.add(Field.block("Release Date", "e.g. 15/12/2026"));
                f.add(Field.block("Items Included", "The IDs in this release, one per line, e.g.\nFT3\nBG12"));
                f.add(Field.block("Deployment Notes", "Order of steps, scripts, settings."));
                f.add(Field.block("Rollback Plan", "How to go back if it fails."));
            }
        }
        f.add(Field.block("Notes", "Anything else."));
        if (team) {
            f.add(Field.line("Status", "One of the FLOWIQ statuses, e.g. Open / Under Analysis / Under Development"));
            f.add(Field.line("Assigned To", "User ID or full name of the person in the IANEL team"));
            f.add(Field.line("Expected Start Date", "The date as dd/mm/yyyy"));
            f.add(Field.line("Expected End Date", "The date as dd/mm/yyyy"));
            f.add(Field.line("Expected Effort (PD)", "Person-days, as a number"));
            f.add(Field.line("Branch Details", "The git branch name"));
        }
        return f;
    }

    /** The line the importer skips: what this file is and how to use it. */
    static String firstLine(ItemType type) {
        return "FLOWIQ FORMAT: " + type.label() + " - keep the labels, replace the grey text, then Save as PDF and upload it";
    }

    public static String fileName(ItemType type, String ext) {
        return "FLOWIQ-format-" + type.label().toLowerCase().replace(' ', '-') + "." + ext;
    }

    // ------------------------------------------------------------------ Word (.docx)
    public byte[] docx(ItemType type, boolean team) {
        StringBuilder body = new StringBuilder();
        body.append(paragraph(run(firstLine(type), "i", "6F7694", 18)));
        body.append(paragraph(run("", null, null, 0)));
        for (Field f : fields(type, team)) {
            if (f.block()) {
                body.append(paragraph(run(f.label() + ":", "b", null, 22), 160));
                for (String hint : f.hint().split("\n")) body.append(paragraph(run(hint, "i", "8A90A8", 22)));
            } else {
                body.append(paragraph(run(f.label() + ": ", "b", null, 22) + run(f.hint(), "i", "8A90A8", 22), 60));
            }
        }
        String document = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>"
                + body
                + "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\""
                + " w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>";
        String contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
                + "</Types>";
        String rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                + "</Relationships>";
        String docRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>";
        String styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:docDefaults><w:rPrDefault><w:rPr>"
                + "<w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\"/><w:sz w:val=\"22\"/></w:rPr></w:rPrDefault>"
                + "<w:pPrDefault><w:pPr><w:spacing w:after=\"40\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults></w:styles>";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            put(zip, "[Content_Types].xml", contentTypes);
            put(zip, "_rels/.rels", rels);
            put(zip, "word/_rels/document.xml.rels", docRels);
            put(zip, "word/document.xml", document);
            put(zip, "word/styles.xml", styles);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(xml.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String paragraph(String runs) {
        return "<w:p>" + runs + "</w:p>";
    }

    private static String paragraph(String runs, int spaceBefore) {
        return "<w:p><w:pPr><w:spacing w:before=\"" + spaceBefore + "\"/></w:pPr>" + runs + "</w:p>";
    }

    /** A run of text; style "b" bold or "i" italic, colour as hex, size in half-points (0 = default). */
    private static String run(String text, String style, String color, int halfPoints) {
        StringBuilder pr = new StringBuilder();
        if ("b".equals(style)) pr.append("<w:b/>");
        if ("i".equals(style)) pr.append("<w:i/>");
        if (color != null) pr.append("<w:color w:val=\"").append(color).append("\"/>");
        if (halfPoints > 0) pr.append("<w:sz w:val=\"").append(halfPoints).append("\"/>");
        return "<w:r>" + (pr.isEmpty() ? "" : "<w:rPr>" + pr + "</w:rPr>") + "<w:t xml:space=\"preserve\">" + xml(text) + "</w:t></w:r>";
    }

    private static String xml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    // ------------------------------------------------------------------ PDF
    public byte[] pdf(ItemType type, boolean team) {
        PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        PDType1Font italic = new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);
        Color hintColour = new Color(138, 144, 168);
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Writer w = new Writer(doc);
            w.text(italic, 9, new Color(111, 118, 148), firstLine(type), null, 0);
            w.gap(8);
            for (Field f : fields(type, team)) {
                if (f.block()) {
                    w.gap(5);
                    w.text(bold, 11, Color.BLACK, f.label() + ":", null, 0);
                    for (String hint : f.hint().split("\n")) w.text(italic, 11, hintColour, hint, null, 0);
                } else {
                    w.text(italic, 11, hintColour, f.hint(), f.label() + ": ", bold.getStringWidth(f.label() + ": ") / 1000 * 11);
                }
            }
            w.close();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Writes lines top to bottom on A4 pages, wrapping long ones. */
    private static final class Writer {
        private static final float MARGIN = 56;
        private final PDDocument doc;
        private final PDType1Font labelFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        private PDPageContentStream cs;
        private float y;

        Writer(PDDocument doc) throws IOException {
            this.doc = doc;
            newPage();
        }

        private void newPage() throws IOException {
            if (cs != null) cs.close();
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            cs = new PDPageContentStream(doc, page);
            y = PDRectangle.A4.getHeight() - MARGIN;
        }

        void gap(float points) {
            y -= points;
        }

        /** A line (wrapped): an optional bold label first, then the text in its font and colour. */
        void text(PDType1Font font, float size, Color colour, String text, String label, float labelWidth) throws IOException {
            float width = PDRectangle.A4.getWidth() - 2 * MARGIN;
            List<String> lines = wrap(text, font, size, width - labelWidth);
            for (int i = 0; i < lines.size(); i++) {
                if (y < MARGIN + size * 2) newPage();
                y -= size * 1.5f;
                cs.beginText();
                cs.newLineAtOffset(MARGIN, y);
                if (i == 0 && label != null) {
                    cs.setNonStrokingColor(Color.BLACK);
                    cs.setFont(labelFont, size);
                    cs.showText(label);
                }
                cs.setNonStrokingColor(colour);
                cs.setFont(font, size);
                cs.showText(lines.get(i));
                cs.endText();
            }
        }

        void close() throws IOException {
            cs.close();
        }

        private static List<String> wrap(String text, PDType1Font font, float size, float width) throws IOException {
            List<String> out = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.split(" ")) {
                String next = line.isEmpty() ? word : line + " " + word;
                if (font.getStringWidth(next) / 1000 * size > width && !line.isEmpty()) {
                    out.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(next);
                }
            }
            out.add(line.toString());
            return out;
        }
    }
}
