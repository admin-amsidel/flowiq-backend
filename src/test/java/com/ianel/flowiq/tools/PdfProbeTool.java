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
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.mockito.Mockito.mock;

/**
 * Diagnostics for a real PDF that does not import as expected: what FLOWIQ's reader finds in it, and how the PDF draws
 * its pictures. Never runs in a normal build:
 * <pre>./mvnw test -Dtest=PdfProbeTool -Dpdf.probe=C:/path/file.pdf</pre>
 */
class PdfProbeTool {

    @Test
    @EnabledIfSystemProperty(named = "pdf.probe", matches = ".+")
    void probe() throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of(System.getProperty("pdf.probe")));
        PdfService pdf = new PdfService(mock(ProductRepository.class), mock(BrandRepository.class),
                mock(AppUserRepository.class), mock(WorkItemRepository.class));
        try {
            ItemDraft d = pdf.readItem(new AuthUser(1L, "admin", "Admin", Role.ADMIN, null), bytes, ItemType.BUG, true);
            System.out.println("PROBE header: " + d.draft().header());
            System.out.println("PROBE extras: " + d.extraSections());
            System.out.println("PROBE images: " + d.images().size() + " " + d.images().stream().map(i -> i.caption() + " " + i.base64().length()).toList());
            System.out.println("PROBE notes: " + d.notes());
            for (int i = 0; i < d.images().size(); i++) {
                Files.write(Path.of(System.getProperty("pdf.probe") + "-" + (i + 1) + ".png"), java.util.Base64.getDecoder().decode(d.images().get(i).base64()));
            }
        } catch (Exception e) {
            System.out.println("PROBE readItem failed: " + e);
        }
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            for (int p = 0; p < doc.getNumberOfPages(); p++) {
                Map<String, Integer> ops = new TreeMap<>();
                PDPage page = doc.getPage(p);
                new PDFStreamEngine() {
                    @Override
                    protected void processOperator(Operator operator, List<COSBase> operands) throws java.io.IOException {
                        String n = operator.getName();
                        if (n.equals("Do") || n.equals("BI") || n.equals("sh") || n.equals("BDC")) ops.merge(n, 1, Integer::sum);
                        super.processOperator(operator, operands);
                    }
                }.processPage(page);
                System.out.println("PROBE page " + (p + 1) + " drawing ops: " + ops + ", xobjects: " + page.getResources().getXObjectNames());
            }
        }
    }
}
