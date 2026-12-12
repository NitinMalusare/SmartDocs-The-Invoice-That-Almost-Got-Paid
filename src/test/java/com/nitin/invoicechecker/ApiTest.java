package com.nitin.invoicechecker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nitin.invoicechecker.persistence.ApprovedInvoiceRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * End-to-end through the HTTP API with the MOCK extractor.
 *
 * <p>These prove the checking pipeline reacts correctly to correct readings. They say nothing about
 * how well the AI reads real documents; the verification run with the real model does that.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "extractor.mode=mock",
        "invoice.today=2026-12-10",
        "app.password=",
        "spring.datasource.url=jdbc:h2:mem:apitest;DB_CLOSE_DELAY=-1"})
class ApiTest {
    private static final Path SAMPLES = Path.of("samples");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired ApprovedInvoiceRepository repo;

    @BeforeEach
    void clean() {
        repo.deleteAll();
    }

    private Map<String, Object> json(MvcResult r) throws Exception {
        return mapper.readValue(r.getResponse().getContentAsString(), new TypeReference<Map<String, Object>>() {
        });
    }

    private MvcResult upload(String name) throws Exception {
        String mime = name.endsWith(".pdf") ? "application/pdf" : "image/jpeg";
        MockMultipartFile file = new MockMultipartFile("file", name, mime, Files.readAllBytes(SAMPLES.resolve(name)));
        return mvc.perform(multipart("/api/extract").file(file)).andReturn();
    }

    private MvcResult approve(Map<String, Object> extracted, String who, boolean ack) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("data", extracted.get("data"));
        body.put("file_hash", extracted.get("file_hash"));
        body.put("approved_by", who);
        body.put("acknowledged", ack);
        return mvc.perform(post("/api/approve").contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body))).andReturn();
    }

    @SuppressWarnings("unchecked")
    private Set<String> codesOf(Map<String, Object> response) {
        return ((List<Map<String, Object>>) response.get("issues")).stream().map(i -> (String) i.get("code")).collect(Collectors.toSet());
    }

    @Test
    @SuppressWarnings("unchecked")
    void manifestSequenceMatchesExpectedVerdicts() throws Exception {
        List<Map<String, Object>> manifest = mapper.readValue(Files.readString(SAMPLES.resolve("manifest.json")),
                new TypeReference<List<Map<String, Object>>>() {
                });
        for (Map<String, Object> entry : manifest) {
            String file = (String) entry.get("file");
            MvcResult r = upload(file);
            assertEquals(200, r.getResponse().getStatus(), file);
            Map<String, Object> j = json(r);
            assertTrue(((List<String>) entry.get("expected_status")).contains(j.get("status")), file + " -> " + j.get("status") + " " + codesOf(j));
            for (String code : (List<String>) entry.get("expected_codes")) {
                assertTrue(codesOf(j).contains(code), file + " should raise " + code + " but raised " + codesOf(j));
            }
            if (Boolean.TRUE.equals(entry.get("approve"))) {
                assertEquals(200, approve(j, "Priya", true).getResponse().getStatus());
            }
        }
    }

    @Test
    void doubleWithdrawalIsBlockedAtApprovalTime() throws Exception {
        Map<String, Object> first = json(upload("01_clean_northgate.pdf"));
        Map<String, Object> second = json(upload("03_duplicate_reissue_northgate.pdf"));
        // Both were uploaded before either was approved, so both looked safe.
        assertEquals("safe", first.get("status"));
        assertEquals("safe", second.get("status"));
        assertEquals(200, approve(first, "Priya", true).getResponse().getStatus());
        MvcResult r = approve(second, "Sam", true); // the server re-checks now
        assertEquals(409, r.getResponse().getStatus());
        assertEquals("do_not_approve", json(r).get("status"));
    }

    @Test
    void reviewItemsNeedAcknowledgementAndAName() throws Exception {
        Map<String, Object> j = json(upload("04_wrong_total_halden.pdf"));
        assertEquals("needs_review", j.get("status"));
        assertEquals(400, approve(j, "Priya", false).getResponse().getStatus());
        assertEquals(400, approve(j, "  ", true).getResponse().getStatus());
        assertEquals(200, approve(j, "Priya", true).getResponse().getStatus());
    }

    @Test
    void clientCannotLieAboutStatus() throws Exception {
        Map<String, Object> j = json(upload("04_wrong_total_halden.pdf"));
        Map<String, Object> body = new HashMap<>();
        body.put("data", j.get("data"));
        body.put("file_hash", j.get("file_hash"));
        body.put("approved_by", "X");
        body.put("acknowledged", false);
        body.put("status", "safe"); // ignored by the server
        mvc.perform(post("/api/approve").contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @SuppressWarnings("unchecked")
    void editingAWrongReadingClearsTheFlag() throws Exception {
        Map<String, Object> j = json(upload("04_wrong_total_halden.pdf"));
        ((Map<String, Object>) j.get("data")).put("total", 576.0);
        Map<String, Object> body = Map.of("data", j.get("data"), "file_hash", j.get("file_hash"));
        MvcResult r = mvc.perform(post("/api/validate").contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body))).andReturn();
        assertEquals("safe", json(r).get("status"));
    }

    @Test
    void badUploadsAreRejected() throws Exception {
        mvc.perform(multipart("/api/extract")).andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/extract").file(new MockMultipartFile("file", "x.txt", "text/plain", "hello".getBytes())))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/extract").file(new MockMultipartFile("file", "x.pdf", "application/pdf", new byte[0])))
                .andExpect(status().isBadRequest());
    }

    @Test
    void healthAndConfig() throws Exception {
        mvc.perform(get("/health")).andExpect(status().isOk());
        mvc.perform(get("/api/config")).andExpect(status().isOk());
    }
}
