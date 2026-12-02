/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.tools;

import com.ianel.flowiq.dto.ItemDtos.ItemDraft;
import com.ianel.flowiq.entity.ItemType;
import com.ianel.flowiq.entity.Role;
import com.ianel.flowiq.repository.AppUserRepository;
import com.ianel.flowiq.repository.BrandRepository;
import com.ianel.flowiq.repository.ProductRepository;
import com.ianel.flowiq.repository.WorkItemRepository;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.service.PdfService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Writes the sample PDFs people copy to import into FLOWIQ (../pdf-templates), then reads each one back with the
 * app's own PdfService to prove it imports. Never runs in a normal build:
 * <pre>./mvnw test -Dtest=PdfTemplatesTool -Dpdf.templates=true</pre>
 */
class PdfTemplatesTool {

    private static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

    /** One line of the sample: a label in bold (may be null) followed by its value, at a font size. */
    private record Line(String label, String text, float size, boolean bold, BufferedImage image) {
        static Line field(String label, String value) {
            return new Line(label, value, 11, false, null);
        }

        static Line text(String text) {
            return new Line(null, text, 11, false, null);
        }

        static Line heading(String text, float size) {
            return new Line(null, text, size, true, null);
        }

        static Line picture(BufferedImage image) {
            return new Line(null, null, 0, false, image);
        }

        static Line gap() {
            return new Line(null, "", 6, false, null);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pdf.templates", matches = "true")
    void writeTemplates() throws IOException {
        Path dir = Path.of("..", "pdf-templates").toAbsolutePath().normalize();
        Files.createDirectories(dir);

        Path bug = dir.resolve("FLOWIQ-sample-bug.pdf");
        write(bug, List.of(
                Line.field("Type", "Bug"),
                Line.field("Header", "Invoice PDF shows the wrong GST total"),
                Line.field("Product", "Ledgiq"),
                Line.field("Brand", "ACME"),
                Line.field("Priority", "High"),
                Line.gap(),
                Line.field("Overview", "The GST total printed on the invoice PDF differs from the screen by a few paise."),
                Line.gap(),
                Line.field("Description", "The rounding of GST differs between the screen and the printed invoice."),
                Line.gap(),
                // sections outside the format: kept, added to the description under their own headings
                Line.field("Steps to Reproduce", ""),
                Line.text("1. Create a sales invoice with three items at 5%, 12% and 18% GST."),
                Line.text("2. Give one item a 10% discount."),
                Line.text("3. Save it and open the printed PDF."),
                Line.field("Expected Result", "The GST total on the PDF equals the total on screen."),
                Line.field("Actual Result", "The PDF total is 0.01 lower when an item has a discount."),
                Line.gap(),
                Line.field("Impacted Areas", "Sales invoice print, GST summary report"),
                Line.gap(),
                Line.field("Test Cases", ""),
                Line.text("TC1: Invoice with one item and no discount: totals match."),
                Line.text("TC2: Invoice with a discount on one item: totals match."),
                Line.text("TC3: GST summary report for the month matches the invoices."),
                Line.gap(),
                Line.field("Expected Start Date", "01/12/2026"),
                Line.field("Expected End Date", "10/12/2026"),
                Line.field("Expected Effort (PD)", "2.5"),
                Line.field("Branch Details", "bugfix/gst-total-rounding"),
                Line.field("Status", "Open"),
                Line.gap(),
                Line.field("Note", "Seen only on invoices with a discount."),
                Line.field("Remarks", "Customer ACME reported it on 28/11/2026."),
                Line.gap(),
                Line.heading("SCREENSHOTS", 11),
                Line.picture(screenshot())));

        Path requirement = dir.resolve("FLOWIQ-sample-requirement.pdf");
        write(requirement, List.of(
                Line.field("Type", "Requirement"),
                Line.field("Header", "Export monthly invoices to Excel"),
                Line.field("Product", "Ledgiq"),
                Line.field("Priority", "Medium"),
                Line.gap(),
                Line.field("Overview", "Accounts team needs all invoices of a month in one spreadsheet for the auditor."),
                Line.gap(),
                Line.field("Description", ""),
                Line.text("Add an Export to Excel button on the Day book."),
                Line.text("One row per invoice: number, date, customer, taxable value, CGST, SGST, IGST, total."),
                Line.text("Cancelled invoices are listed but marked as cancelled."),
                Line.gap(),
                Line.field("Impacted Areas", "Day book, Reports"),
                Line.gap(),
                Line.field("Test Cases", ""),
                Line.text("TC1: Export March 2026 and open it in Excel; row count equals the Day book."),
                Line.text("TC2: Totals in the sheet equal the GST summary for the month.")));

        Path document = dir.resolve("FLOWIQ-sample-functionality-document.pdf");
        write(document, List.of(
                Line.heading("Ledgiq Billing - Functionality Document", 20),
                Line.gap(),
                Line.heading("1. Introduction", 14),
                Line.text("This document describes how sales invoices are created, approved and printed in Ledgiq."),
                Line.text("It is meant for the development, testing and support teams."),
                Line.gap(),
                Line.heading("2. Invoice Flow", 14),
                Line.text("An invoice starts as a draft, is checked by the accountant and is then posted."),
                Line.text("Posting updates the ledgers, the stock and the GST registers in one step."),
                Line.picture(flowDiagram()),
                Line.gap(),
                Line.heading("3. Business Rules", 14),
                Line.text("- The invoice number is given when the invoice is posted, never before."),
                Line.text("- A posted invoice cannot be deleted; it can only be cancelled."),
                Line.text("- GST is worked out per item and rounded to two decimals per line."),
                Line.gap(),
                Line.heading("4. Printing", 14),
                Line.text("The printed invoice shows the company logo, the GST breakup and the amount in words.")));

        // the downloadable format of every category (as the IANEL team gets it), Word and PDF
        com.ianel.flowiq.service.TemplateService formats = new com.ianel.flowiq.service.TemplateService();
        for (ItemType t : ItemType.values()) {
            Files.write(dir.resolve(com.ianel.flowiq.service.TemplateService.fileName(t, "docx")), formats.docx(t, true));
            Files.write(dir.resolve(com.ianel.flowiq.service.TemplateService.fileName(t, "pdf")), formats.pdf(t, true));
        }

        verify(bug, requirement, document);
        System.out.println("Sample PDFs written to " + dir);
    }

    /** Reads every sample back with FLOWIQ's own reader: what an upload would produce. */
    private static void verify(Path bug, Path requirement, Path document) throws IOException {
        PdfService pdf = new PdfService(mock(ProductRepository.class), mock(BrandRepository.class),
                mock(AppUserRepository.class), mock(WorkItemRepository.class));
        AuthUser admin = new AuthUser(1L, "admin", "Admin", Role.ADMIN, null);

        ItemDraft b = pdf.readItem(admin, Files.readAllBytes(bug), ItemType.STORY, true);
        System.out.println("BUG SAMPLE -> " + b.draft() + "\n  notes: " + b.notes());
        assertEquals(ItemType.BUG, b.draft().type());
        assertEquals("Invoice PDF shows the wrong GST total", b.draft().header());
        System.out.println("BUG DESCRIPTION ->\n" + b.draft().description());
        // the description first, then every section outside the format under its own heading, in the PDF's order
        assertEquals("The rounding of GST differs between the screen and the printed invoice.\n\n"
                + "Steps to Reproduce:\n1. Create a sales invoice with three items at 5%, 12% and 18% GST.\n"
                + "2. Give one item a 10% discount.\n3. Save it and open the printed PDF.\n\n"
                + "Expected Result: The GST total on the PDF equals the total on screen.\n\n"
                + "Actual Result: The PDF total is 0.01 lower when an item has a discount.\n\n"
                + "Note: Seen only on invoices with a discount.\n\n"
                + "Remarks: Customer ACME reported it on 28/11/2026.", b.draft().description());
        assertEquals(List.of("Steps to Reproduce", "Expected Result", "Actual Result", "Note", "Remarks"), b.extraSections());
        // TC1: ... lines stay in the test cases; the screenshot comes along to be attached
        assertEquals("TC1: Invoice with one item and no discount: totals match.\n"
                + "TC2: Invoice with a discount on one item: totals match.\n"
                + "TC3: GST summary report for the month matches the invoices.", b.draft().testCases());
        assertEquals(1, b.images().size());
        assertEquals("image/png", b.images().get(0).contentType());

        // the format is mandatory: no "Header:" line, no item
        Path noHeader = bug.resolveSibling("no-header.pdf");
        write(noHeader, List.of(Line.text("Login fails"), Line.field("Description", "Spinner never stops")));
        try {
            org.junit.jupiter.api.Assertions.assertThrows(com.ianel.flowiq.exception.ApiException.class,
                    () -> pdf.readItem(admin, Files.readAllBytes(noHeader), ItemType.BUG, true));
        } finally {
            Files.deleteIfExists(noHeader);
        }
        assertEquals("2026-12-10", String.valueOf(b.draft().expectedEndDate()));
        assertEquals(0, b.draft().expectedEffortPd().compareTo(new java.math.BigDecimal("2.5")));
        assertEquals("bugfix/gst-total-rounding", b.draft().branchDetails());

        ItemDraft r = pdf.readItem(admin, Files.readAllBytes(requirement), ItemType.BUG, true);
        System.out.println("REQUIREMENT SAMPLE -> " + r.draft() + "\n  notes: " + r.notes());
        assertEquals(ItemType.REQUIREMENT, r.draft().type());
        assertEquals("Export monthly invoices to Excel", r.draft().header());
        // a sentence with a colon inside the description stays part of it
        assertTrue(r.extraSections().isEmpty(), "no extra sections: " + r.extraSections());
        assertTrue(r.draft().description().contains("\nOne row per invoice: number, date, customer"));

        PdfService.ParsedDocument d = pdf.readDocument(Files.readAllBytes(document), "sample.pdf", true, false);
        List<String> headings = d.sections().stream().map(PdfService.ParsedSection::heading).toList();
        System.out.println("DOCUMENT SAMPLE -> title: " + d.title() + ", sections: " + headings + ", images: " + d.images());
        assertEquals("Ledgiq Billing - Functionality Document", d.title());
        assertEquals(List.of("1. Introduction", "2. Invoice Flow", "3. Business Rules", "4. Printing"), headings);
        assertEquals(1, d.images());
        assertEquals(1, d.sections().get(1).images().size(), "the diagram stays with its section");
    }

    private static void write(Path file, List<Line> lines) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            float margin = 56;
            float width = PDRectangle.A4.getWidth() - 2 * margin;
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            float y = PDRectangle.A4.getHeight() - margin;
            for (Line l : lines) {
                if (l.image() != null) {
                    float h = width * l.image().getHeight() / l.image().getWidth();
                    if (y - h < margin) {
                        cs.close();
                        page = new PDPage(PDRectangle.A4);
                        doc.addPage(page);
                        cs = new PDPageContentStream(doc, page);
                        y = PDRectangle.A4.getHeight() - margin;
                    }
                    y -= h + 6;
                    cs.drawImage(LosslessFactory.createFromImage(doc, l.image()), margin, y, width, h);
                    y -= 6;
                    continue;
                }
                PDType1Font font = l.bold() ? BOLD : REGULAR;
                String labelText = l.label() == null ? "" : l.label() + ": ";
                float labelWidth = BOLD.getStringWidth(labelText) / 1000 * l.size();
                List<String> wrapped = wrap(l.text(), font, l.size(), width - labelWidth);
                for (int i = 0; i < wrapped.size(); i++) {
                    if (y < margin + l.size()) {
                        cs.close();
                        page = new PDPage(PDRectangle.A4);
                        doc.addPage(page);
                        cs = new PDPageContentStream(doc, page);
                        y = PDRectangle.A4.getHeight() - margin;
                    }
                    y -= l.size() * 1.5f;
                    cs.beginText();
                    cs.newLineAtOffset(margin, y);
                    if (i == 0 && !labelText.isEmpty()) {
                        cs.setFont(BOLD, l.size());
                        cs.showText(labelText);
                    }
                    cs.setFont(font, l.size());
                    cs.showText(wrapped.get(i));
                    cs.endText();
                }
            }
            cs.close();
            doc.save(file.toFile());
        }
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

    /** A pretend screenshot of the invoice totals, as a picture embedded in the bug report. */
    private static BufferedImage screenshot() {
        BufferedImage img = new BufferedImage(900, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(246, 247, 255));
        g.fillRect(0, 0, 900, 300);
        g.setColor(new Color(63, 81, 245));
        g.fillRect(0, 0, 900, 44);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 22));
        g.drawString("Invoice INV-1043 - totals", 20, 30);
        g.setColor(new Color(29, 36, 69));
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 22));
        String[][] rows = {{"Taxable value", "12,450.00"}, {"CGST", "1,120.49"}, {"SGST", "1,120.49"}, {"Total", "14,690.98"}};
        for (int i = 0; i < rows.length; i++) {
            g.drawString(rows[i][0], 40, 100 + i * 48);
            g.drawString(rows[i][1], 700, 100 + i * 48);
        }
        g.setColor(new Color(180, 35, 24));
        g.setStroke(new BasicStroke(4));
        g.drawRoundRect(680, 225, 190, 40, 12, 12);
        g.dispose();
        return img;
    }

    /** A small flow diagram, as a picture embedded in the document. */
    private static BufferedImage flowDiagram() {
        BufferedImage img = new BufferedImage(960, 220, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 960, 220);
        String[] steps = {"Draft", "Checked", "Posted", "Printed"};
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        for (int i = 0; i < steps.length; i++) {
            int x = 30 + i * 235;
            g.setColor(new Color(63, 81, 245));
            g.fillRoundRect(x, 60, 180, 100, 24, 24);
            g.setColor(Color.WHITE);
            g.drawString(steps[i], x + 90 - g.getFontMetrics().stringWidth(steps[i]) / 2, 120);
            if (i < steps.length - 1) {
                g.setColor(new Color(90, 99, 128));
                g.setStroke(new BasicStroke(4));
                g.drawLine(x + 185, 110, x + 228, 110);
                g.fillPolygon(new int[]{x + 230, x + 216, x + 216}, new int[]{110, 100, 120}, 3);
            }
        }
        g.dispose();
        return img;
    }
}
