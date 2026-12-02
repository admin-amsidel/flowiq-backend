/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq;

import com.jayway.jsonpath.JsonPath;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * The whole app over HTTP on a real, throwaway PostgreSQL: Flyway builds the schema (the revert scripts beside the
 * migrations are left alone), Hibernate validates the entities against it, and a brand's bug goes from being raised to
 * evaluated, assigned, reported on and deleted, with its history. PDFs are read into items and documents.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FlowiqFlowTest {

    private static final EmbeddedPostgres PG;

    static {
        try {
            PG = EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
    }

    @AfterAll
    static void stop() throws IOException {
        PG.close();
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void aBrandRaisesABugAndTheTeamTracksItToTheEnd() throws Exception {
        String admin = adminToken();
        mvc.perform(auth(get("/api/auth/access"), admin)).andExpect(status().isOk()).andExpect(jsonPath("$.all").value(true));
        mvc.perform(auth(get("/api/lookups"), null)).andExpect(status().isUnauthorized());

        // masters and people
        long product = id(create(admin, "/api/products", "{\"code\":\"fiq\",\"name\":\"FLOWIQ\"}"));
        long otherProduct = id(create(admin, "/api/products", "{\"code\":\"LDQ\",\"name\":\"Ledgiq\"}"));
        // the brand uses only FLOWIQ; dev1 works on the brand, tester1 does not
        long brand = id(create(admin, "/api/brands", "{\"code\":\"ACME\",\"name\":\"Acme Retail\",\"contactEmail\":\"it@acme.test\","
                + "\"productIds\":[" + product + "]}"));
        mvc.perform(auth(get("/api/brands"), admin)).andExpect(jsonPath("$[0].productIds[0]").value((int) product));
        long devId = id(create(admin, "/api/users", "{\"userId\":\"dev1\",\"name\":\"Dev One\",\"role\":\"DEVELOPER\",\"password\":\"Dev@12345\","
                + "\"brandIds\":[" + brand + "]}"));
        long testerId = id(create(admin, "/api/users", "{\"userId\":\"tester1\",\"name\":\"Tess Ter\",\"role\":\"TESTER\",\"password\":\"Test@12345\"}"));
        create(admin, "/api/users", "{\"userId\":\"acme1\",\"name\":\"Acme User\",\"role\":\"BRAND\",\"brandId\":" + brand + ",\"password\":\"Acme@1234\"}");
        mvc.perform(auth(get("/api/lookups"), admin))
                .andExpect(jsonPath("$.brands[0].productIds", hasItem((int) product)))
                .andExpect(jsonPath("$.assignees[?(@.userId == 'dev1')].brandIds[0]", hasItem((int) brand)));
        // owners: the first may be made by an admin; this test's admin is the starting owner, who may make more
        create(admin, "/api/users", "{\"userId\":\"owner2\",\"name\":\"Second Owner\",\"role\":\"OWNER\",\"password\":\"Own@12345\"}");
        json(post("/api/users"), admin, "{\"userId\":\"x\",\"name\":\"X\",\"role\":\"BRAND\",\"password\":\"Acme@1234\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("brand")));
        // first sign-in with a temporary password: nothing but the auth APIs until it is replaced
        String temporary = login("dev1", "Dev@12345");
        mvc.perform(auth(get("/api/lookups"), temporary)).andExpect(status().isForbidden());
        String dev = changePassword(temporary, "Dev@12345", "Dev@54321");
        String acme = changePassword(login("acme1", "Acme@1234"), "Acme@1234", "Acme@4321");

        // the brand sees only Requirements and Bugs; it may raise a bug but not a feature
        mvc.perform(auth(get("/api/auth/access"), acme)).andExpect(jsonPath("$.codes", hasItems("BUGS", "REQUIREMENTS")))
                .andExpect(jsonPath("$.codes", not(hasItem("FEATURES"))));
        json(post("/api/items"), acme, "{\"type\":\"FEATURE\",\"header\":\"x\"}").andExpect(status().isForbidden());
        json(post("/api/items"), acme, "{\"type\":\"BUG\",\"header\":\"x\",\"status\":\"UNDER_TESTING\"}")
                .andExpect(status().isForbidden());
        // the brand's products only
        json(post("/api/items"), acme, "{\"type\":\"BUG\",\"header\":\"x\",\"productId\":" + otherProduct + "}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("not one of Acme Retail's products")));
        String bug = body(json(post("/api/items"), acme, "{\"type\":\"BUG\",\"header\":\"Login fails on Safari\","
                + "\"description\":\"Spinner never stops\",\"productId\":" + product + ",\"brandId\":999,\"priority\":\"HIGH\"}"));
        long bugId = ((Number) JsonPath.read(bug, "$.id")).longValue();
        assertEquals("BG1", JsonPath.read(bug, "$.code"));
        assertEquals("OPEN", JsonPath.read(bug, "$.status"));
        assertEquals((int) brand, ((Number) JsonPath.read(bug, "$.brandId")).intValue(), "a brand always raises for its own brand");

        // only someone who works on the brand (or an owner / admin) can be assigned the brand's item
        String yesterday = LocalDate.now().minusDays(1).toString();
        json(put("/api/items/" + bugId), dev, "{\"header\":\"Login fails on Safari\",\"productId\":" + product + ",\"brandId\":" + brand
                + ",\"assignedToId\":" + testerId + ",\"version\":0}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("does not work on Acme Retail")));

        // the team evaluates and assigns it: status moves to Assigned by itself, every change goes to the history
        String evaluated = body(json(put("/api/items/" + bugId), dev, "{\"header\":\"Login fails on Safari 17\",\"description\":\"Spinner never stops\","
                + "\"productId\":" + product + ",\"brandId\":" + brand + ",\"priority\":\"HIGH\",\"assignedToId\":" + devId
                + ",\"expectedEffortPd\":2.5,\"expectedEndDate\":\"" + yesterday + "\",\"branchDetails\":\"bugfix/BG1-safari\",\"version\":0}"));
        assertEquals("ASSIGNED", JsonPath.read(evaluated, "$.status"));
        assertEquals(true, JsonPath.read(evaluated, "$.overdue"));
        mvc.perform(auth(get("/api/items/" + bugId + "/history"), dev)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].field", hasItems("Header", "Status", "Assigned to", "Expected effort (PD)", "Branch details")))
                .andExpect(jsonPath("$[?(@.field == 'Status')].newValue", hasItem("Assigned")));
        // a stale copy is refused; the brand can no longer change it once the team has picked it up
        json(put("/api/items/" + bugId), dev, "{\"header\":\"x\",\"version\":0}").andExpect(status().isConflict());
        json(put("/api/items/" + bugId), acme, "{\"header\":\"x\"}").andExpect(status().isForbidden());

        // a second bug gets the next number; a team feature stays out of the brand's sight
        String bug2 = body(json(post("/api/items"), acme, "{\"type\":\"BUG\",\"header\":\"Typo on invoice\",\"status\":\"DRAFT\"}"));
        assertEquals("BG2", JsonPath.read(bug2, "$.code"));
        String feature = body(json(post("/api/items"), dev, "{\"type\":\"FEATURE\",\"header\":\"Single sign-on\",\"expectedEffortPd\":10}"));
        assertEquals("FT1", JsonPath.read(feature, "$.code"));
        mvc.perform(auth(get("/api/items"), acme)).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(auth(get("/api/items").param("type", "BUG").param("overdue", "true"), dev)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(auth(get("/api/items/" + ((Number) JsonPath.read(feature, "$.id")).longValue()), acme)).andExpect(status().isForbidden());

        // reports (other tests share the database, so the total is whatever the dev can see)
        int seen = ((java.util.List<?>) JsonPath.read(body(mvc.perform(auth(get("/api/items"), dev))), "$")).size();
        mvc.perform(auth(get("/api/reports/summary"), dev)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.total").value(seen)).andExpect(jsonPath("$.totals.overdue").value(1))
                .andExpect(jsonPath("$.totals.openEffortPd").value(12.5))
                .andExpect(jsonPath("$.byAssignee[?(@.label == 'Dev One')].total", hasItem(1)))
                .andExpect(jsonPath("$.overdue[0].item.code").value("BG1"));
        mvc.perform(auth(get("/api/reports/dashboard"), acme)).andExpect(jsonPath("$.totals.total").value(2));
        mvc.perform(auth(get("/api/reports/summary"), acme)).andExpect(status().isForbidden());

        // only admins delete; the history outlives the item
        mvc.perform(auth(delete("/api/items/" + bugId), dev)).andExpect(status().isForbidden());
        mvc.perform(auth(delete("/api/items/" + bugId), admin)).andExpect(status().isOk());
        mvc.perform(auth(get("/api/history"), admin)).andExpect(jsonPath("$[0].action").value("DELETE"))
                .andExpect(jsonPath("$[0].entityCode").value("BG1"));
        mvc.perform(auth(get("/api/history"), dev)).andExpect(status().isForbidden());
        json(put("/api/menu-access/ROLE/TESTER"), dev, "{\"checkpoints\":[\"100\"]}").andExpect(status().isForbidden());
    }

    @Test
    void commentsAndFilesTrackTheWorkAndClosingNeedsAComment() throws Exception {
        String admin = adminToken();
        String item = body(json(post("/api/items"), admin, "{\"type\":\"STORY\",\"header\":\"Customer can download statements\"}"));
        long id = ((Number) JsonPath.read(item, "$.id")).longValue();
        String code = JsonPath.read(item, "$.code");

        // a status change may carry a comment; closing without one is refused
        json(put("/api/items/" + id), admin, "{\"header\":\"Customer can download statements\",\"status\":\"UNDER_DEVELOPMENT\","
                + "\"comment\":\"Started on the API\"}").andExpect(status().isOk());
        json(put("/api/items/" + id), admin, "{\"header\":\"Customer can download statements\",\"status\":\"RESOLVED\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("needs a comment")));
        json(put("/api/items/" + id), admin, "{\"header\":\"Customer can download statements\",\"status\":\"RESOLVED\",\"comment\":\"   \"}")
                .andExpect(status().isBadRequest());
        json(put("/api/items/" + id), admin, "{\"header\":\"Customer can download statements\",\"status\":\"RESOLVED\","
                + "\"comment\":\"Released in 2.4, verified by QA\"}").andExpect(status().isOk()).andExpect(jsonPath("$.commentCount").value(2));

        // a plain comment, then a file on it and a file on the item
        String comment = body(json(post("/api/items/" + id + "/comments"), admin, "{\"body\":\"Proof attached\"}"));
        long commentId = ((Number) JsonPath.read(comment, "$.id")).longValue();
        mvc.perform(auth(multipart("/api/items/" + id + "/attachments")
                        .file(new MockMultipartFile("file", "proof.png", "image/png", png())).param("commentId", String.valueOf(commentId)), admin))
                .andExpect(status().isOk());
        String excel = body(mvc.perform(auth(multipart("/api/items/" + id + "/attachments")
                .file(new MockMultipartFile("file", "test-results.xlsx", "application/octet-stream", new byte[]{80, 75, 3, 4}))
                .param("description", "UAT sign-off"), admin)));
        long excelId = ((Number) JsonPath.read(excel, "$.id")).longValue();
        mvc.perform(auth(multipart("/api/items/" + id + "/attachments").file(new MockMultipartFile("file", "run.exe", "application/octet-stream", new byte[]{1})), admin))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("cannot be uploaded")));

        mvc.perform(auth(get("/api/items/" + id + "/comments"), admin))
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].body").value("Proof attached"))
                .andExpect(jsonPath("$[0].attachments[0].fileName").value("proof.png"))
                .andExpect(jsonPath("$[1].statusFrom").value("UNDER_DEVELOPMENT"))
                .andExpect(jsonPath("$[1].statusTo").value("RESOLVED"))
                .andExpect(jsonPath("$[1].createdAt").exists());
        mvc.perform(auth(get("/api/items/" + id + "/attachments"), admin)).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(auth(get("/api/items/" + id + "/attachments/" + excelId), admin)).andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition", containsString("attachment")));
        mvc.perform(auth(get("/api/items/" + id + "/history"), admin))
                .andExpect(jsonPath("$[*].action", hasItems("COMMENT", "UPLOAD")))
                .andExpect(jsonPath("$[?(@.field == 'Comment (Under development -> Resolved)')].newValue", hasItem("Released in 2.4, verified by QA")));

        // creating an item already closed needs a comment too; only owners and admins delete files
        json(post("/api/items"), admin, "{\"type\":\"STORY\",\"header\":\"x\",\"status\":\"CANCELLED\"}").andExpect(status().isBadRequest());
        String tester = changePassword(login(createUser(admin, "tester9", "TESTER"), "Test@12345"), "Test@12345", "Test@54321");
        mvc.perform(auth(delete("/api/items/" + id + "/attachments/" + excelId), tester)).andExpect(status().isForbidden());
        json(post("/api/items/" + id + "/comments"), tester, "{\"body\":\"Re-tested, fine\"}").andExpect(status().isOk());
        mvc.perform(auth(delete("/api/items/" + id + "/attachments/" + excelId), admin)).andExpect(status().isOk());
        assertTrue(code.startsWith("ST"));
    }

    private String createUser(String admin, String userId, String role) throws Exception {
        create(admin, "/api/users", "{\"userId\":\"" + userId + "\",\"name\":\"" + userId + "\",\"role\":\"" + role + "\",\"password\":\"Test@12345\"}");
        return userId;
    }

    @Test
    void everyCategorysDownloadableFormatReadsBackIntoADraft() throws Exception {
        String admin = adminToken();
        java.util.Map<String, List<String>> sections = java.util.Map.of(
                "BUG", List.of("Steps to Reproduce", "Expected Result", "Actual Result", "Environment", "Screenshots", "Notes"),
                "REQUIREMENT", List.of("Business Need", "Notes"),
                "FEATURE", List.of("Scope", "Out of Scope", "Notes"),
                "STORY", List.of("User Story", "Notes"),
                "RELEASE", List.of("Release Version", "Release Date", "Items Included", "Deployment Notes", "Rollback Plan", "Notes"));
        for (var e : sections.entrySet()) {
            String type = e.getKey();
            // Word: a real .docx (a zip with the document inside)
            MvcResult word = mvc.perform(auth(get("/api/items/template/" + type), admin)).andExpect(status().isOk())
                    .andExpect(header().string("Content-Disposition", containsString(".docx"))).andReturn();
            byte[] docx = word.getResponse().getContentAsByteArray();
            assertEquals('P', (char) docx[0]);
            assertEquals('K', (char) docx[1]);
            try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(docx))) {
                List<String> names = new java.util.ArrayList<>();
                for (var z = zip.getNextEntry(); z != null; z = zip.getNextEntry()) names.add(z.getName());
                assertTrue(names.contains("word/document.xml"), names.toString());
            }
            // PDF: uploaded as it is, it reads back with the right type, its own sections, and nothing refused
            byte[] pdf = mvc.perform(auth(get("/api/items/template/" + type).param("format", "pdf"), admin))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            String draft = body(mvc.perform(auth(multipart("/api/items/read-pdf")
                    .file(new MockMultipartFile("file", "format.pdf", "application/pdf", pdf)), admin)));
            assertEquals(type, JsonPath.read(draft, "$.draft.type"), type);
            assertEquals(e.getValue(), JsonPath.read(draft, "$.extraSections"), type);
            String description = JsonPath.read(draft, "$.draft.description");
            assertFalse(description.contains("FLOWIQ FORMAT"), "the format's first line is skipped: " + description);
            assertNull(JsonPath.read(draft, "$.draft.priority"), "a hint left as it is is not taken for a priority");
            assertNull(JsonPath.read(draft, "$.draft.expectedEffortPd"), "nor for an effort");
        }
    }

    @Test
    void aLabelledPdfBecomesADraftItem() throws Exception {
        String admin = adminToken();
        byte[] pdf = pdf(List.of(
                new Text("Type: Requirement", 11, false), new Text("Header: Export invoices to Excel", 11, false),
                new Text("Overview: Accounts want a monthly export", 11, false),
                new Text("Description:", 11, false), new Text("All invoices of a month in one sheet,", 11, false),
                new Text("with GST split per rate.", 11, false),
                new Text("Impacted Areas: Reports, Invoices", 11, false), new Text("Test Cases: Export March; open in Excel", 11, false),
                new Text("Priority: Major", 11, false), new Text("Expected End Date: 31/12/2026", 11, false),
                new Text("Expected Effort (PD): 4.5 days", 11, false)), false);
        String draft = body(mvc.perform(auth(multipart("/api/items/read-pdf")
                .file(new MockMultipartFile("file", "req.pdf", "application/pdf", pdf)).param("type", "BUG"), admin)));
        assertEquals("REQUIREMENT", JsonPath.read(draft, "$.draft.type"));
        assertEquals("Export invoices to Excel", JsonPath.read(draft, "$.draft.header"));
        assertEquals("All invoices of a month in one sheet,\nwith GST split per rate.", JsonPath.read(draft, "$.draft.description"));
        assertEquals("Reports, Invoices", JsonPath.read(draft, "$.draft.impactedAreas"));
        assertEquals("HIGH", JsonPath.read(draft, "$.draft.priority"));
        assertEquals("2026-12-31", JsonPath.read(draft, "$.draft.expectedEndDate"));
        assertEquals(4.5, ((Number) JsonPath.read(draft, "$.draft.expectedEffortPd")).doubleValue());
        assertEquals("PDF", JsonPath.read(draft, "$.draft.source"));

        mvc.perform(auth(multipart("/api/items/read-pdf")
                        .file(new MockMultipartFile("file", "x.pdf", "application/pdf", "hello".getBytes())), admin))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error", containsString("not a PDF")));
    }

    @Test
    void aPdfBecomesADocumentWithSectionsAndImages() throws Exception {
        String admin = adminToken();
        byte[] pdf = pdf(List.of(
                new Text("Billing Module Specification", 22, true),
                new Text("1. Introduction", 15, true), new Text("This document describes billing.", 11, false),
                new Text("It covers invoices and receipts.", 11, false),
                new Text("2. Invoice Flow", 15, true), new Text("An invoice is created from an order.", 11, false)), true);
        String result = body(mvc.perform(auth(multipart("/api/documents/import-pdf")
                .file(new MockMultipartFile("file", "billing.pdf", "application/pdf", pdf)), admin)));
        assertEquals("Billing Module Specification", JsonPath.read(result, "$.document.title"));
        assertEquals(List.of("1. Introduction", "2. Invoice Flow"), JsonPath.read(result, "$.document.sections[*].heading"));
        assertEquals("This document describes billing.\nIt covers invoices and receipts.",
                JsonPath.read(result, "$.document.sections[0].content"));
        assertEquals(1, ((Number) JsonPath.read(result, "$.images")).intValue());
        long docId = ((Number) JsonPath.read(result, "$.document.id")).longValue();
        List<Number> assetIds = JsonPath.read(result, "$.document.sections[*].assets[*].id");
        assertEquals(1, assetIds.size());
        mvc.perform(auth(get("/api/documents/" + docId + "/assets/" + assetIds.get(0)), admin))
                .andExpect(status().isOk()).andExpect(content().contentType("image/png"));

        // a section typed in and an image uploaded to it
        String section = body(json(post("/api/documents/" + docId + "/sections"), admin, "{\"heading\":\"3. Receipts\",\"content\":\"Money in.\"}"));
        long sectionId = ((Number) JsonPath.read(section, "$.id")).longValue();
        mvc.perform(auth(multipart("/api/documents/" + docId + "/assets").file(new MockMultipartFile("file", "flow.png", "image/png", png()))
                .param("sectionId", String.valueOf(sectionId)).param("caption", "Receipt flow"), admin)).andExpect(status().isOk());
        mvc.perform(auth(multipart("/api/documents/" + docId + "/assets").file(new MockMultipartFile("file", "run.exe", "application/octet-stream", new byte[]{1})), admin))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(get("/api/documents/" + docId), admin)).andExpect(jsonPath("$.sections", hasSize(3)))
                .andExpect(jsonPath("$.sections[2].assets[0].caption").value("Receipt flow"));
        mvc.perform(auth(get("/api/documents/" + docId + "/history"), admin)).andExpect(jsonPath("$[*].action", hasItems("CREATE", "ADD_SECTION", "UPLOAD")));
    }

    // ------------------------------------------------------------------ helpers
    private record Text(String text, float size, boolean bold) {
    }

    private String adminToken() throws Exception {
        MvcResult r = json(post("/api/auth/login"), null, "{\"userId\":\"admin\",\"password\":\"Admin#2026\"}").andReturn();
        if (r.getResponse().getStatus() == 200) return JsonPath.read(r.getResponse().getContentAsString(), "$.token");
        return changePassword(login("admin", "Flow@2026"), "Flow@2026", "Admin#2026");
    }

    private String login(String user, String password) throws Exception {
        return JsonPath.read(body(json(post("/api/auth/login"), null,
                "{\"userId\":\"" + user + "\",\"password\":\"" + password + "\"}")), "$.token");
    }

    private String changePassword(String token, String current, String fresh) throws Exception {
        return JsonPath.read(body(json(post("/api/auth/change-password"), token,
                "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + fresh + "\"}")), "$.token");
    }

    private String create(String token, String url, String json) throws Exception {
        return body(json(post(url), token, json));
    }

    private static long id(String json) {
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private static <B extends AbstractMockHttpServletRequestBuilder<B>> B auth(B b, String token) {
        return token == null ? b : b.header("Authorization", "asd " + token);
    }

    private org.springframework.test.web.servlet.ResultActions json(MockHttpServletRequestBuilder b, String token, String json) throws Exception {
        return mvc.perform(auth(b, token).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        MvcResult res = r.andReturn();
        assertEquals(200, res.getResponse().getStatus(), () -> {
            try {
                return res.getResponse().getContentAsString();
            } catch (Exception e) {
                return "";
            }
        });
        return res.getResponse().getContentAsString();
    }

    private static byte[] pdf(List<Text> lines, boolean withImage) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float y = 740;
                for (Text t : lines) {
                    cs.beginText();
                    cs.setFont(t.bold() ? bold : regular, t.size());
                    cs.newLineAtOffset(60, y);
                    cs.showText(t.text());
                    cs.endText();
                    y -= t.size() * 1.6f;
                }
                if (withImage) {
                    BufferedImage bi = new BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB);
                    PDImageXObject img = LosslessFactory.createFromImage(doc, bi);
                    cs.drawImage(img, 60, y - 100, 120, 80);
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] png() throws IOException {
        BufferedImage bi = new BufferedImage(60, 40, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = bi.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 60, 40);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(bi, "png", out);
        return out.toByteArray();
    }
}
