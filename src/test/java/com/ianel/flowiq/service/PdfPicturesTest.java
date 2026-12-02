/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.ItemDtos.ItemDraft;
import com.ianel.flowiq.entity.ItemType;
import com.ianel.flowiq.entity.Role;
import com.ianel.flowiq.repository.AppUserRepository;
import com.ianel.flowiq.repository.BrandRepository;
import com.ianel.flowiq.repository.ProductRepository;
import com.ianel.flowiq.repository.WorkItemRepository;
import com.ianel.flowiq.security.AuthUser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDInlineImage;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Pictures in item PDFs, the way real tools write them: diagrams drawn with shapes (Word shapes, SmartArt, charts,
 * draw.io: lines and filled areas, not pictures) are found and taken as a picture of that part of the page; a table's
 * thin borders are not taken for a diagram; and a picture stored inline in the page is read like any other.
 */
class PdfPicturesTest {

    private final PdfService pdf = new PdfService(mock(ProductRepository.class), mock(BrandRepository.class),
            mock(AppUserRepository.class), mock(WorkItemRepository.class));
    private final AuthUser admin = new AuthUser(1L, "admin", "Admin", Role.ADMIN, null);

    private interface Drawing {
        void draw(PDDocument doc, PDPageContentStream cs) throws IOException;
    }

    private static byte[] pdfWith(Drawing drawing) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.newLineAtOffset(60, 740);
                cs.showText("Header: Approval flow is wrong");
                cs.endText();
                drawing.draw(doc, cs);
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void aDiagramDrawnWithShapesIsTakenAsAPicture() throws IOException {
        byte[] file = pdfWith((doc, cs) -> {
            // two boxes and a connector between them, as Word draws them
            cs.setNonStrokingColor(new Color(23, 96, 135));
            cs.addRect(80, 520, 140, 60);
            cs.fill();
            cs.addRect(300, 520, 140, 60);
            cs.fill();
            cs.setStrokingColor(Color.DARK_GRAY);
            cs.moveTo(220, 550);
            cs.lineTo(300, 550);
            cs.stroke();
        });
        ItemDraft d = pdf.readItem(admin, file, ItemType.BUG, true);
        assertEquals(1, d.images().size(), "one diagram: " + d.images());
        assertTrue(d.images().get(0).caption().contains("diagram"));
        assertTrue(d.notes().stream().anyMatch(n -> n.contains("diagram drawn with shapes")), d.notes().toString());
    }

    @Test
    void aTableOfThinLinesIsNotADiagram() throws IOException {
        byte[] file = pdfWith((doc, cs) -> {
            cs.setStrokingColor(Color.BLACK);
            for (int row = 0; row <= 4; row++) { // the rows' borders
                cs.moveTo(60, 600 - row * 20);
                cs.lineTo(500, 600 - row * 20);
            }
            for (int col = 0; col <= 3; col++) { // the columns' borders
                cs.moveTo(60 + col * 146.67f, 600);
                cs.lineTo(60 + col * 146.67f, 520);
            }
            cs.stroke();
            // and a white box, as some tools paint behind text: not seen, so not a diagram
            cs.setNonStrokingColor(Color.WHITE);
            cs.addRect(60, 300, 300, 150);
            cs.fill();
        });
        ItemDraft d = pdf.readItem(admin, file, ItemType.BUG, true);
        assertTrue(d.images().isEmpty(), "no pictures: " + d.images());
    }

    @Test
    void aPictureStoredInlineInThePageIsRead() throws IOException {
        byte[] file = pdfWith((doc, cs) -> {
            int w = 64;
            int h = 64;
            byte[] rgb = new byte[w * h * 3];
            for (int i = 0; i < rgb.length; i += 3) rgb[i] = (byte) 200; // red
            COSDictionary params = new COSDictionary();
            params.setInt(COSName.W, w);
            params.setInt(COSName.H, h);
            params.setInt(COSName.BPC, 8);
            params.setItem(COSName.CS, COSName.DEVICERGB);
            cs.drawImage(new PDInlineImage(params, rgb, null), 60, 400, 128, 128);
        });
        ItemDraft d = pdf.readItem(admin, file, ItemType.BUG, true);
        assertEquals(1, d.images().size(), "the inline picture: " + d.images());
        assertTrue(d.images().get(0).caption().contains("picture"));
    }
}
