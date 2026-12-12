package com.nitin.invoicechecker.web;

import com.nitin.invoicechecker.extract.ExtractionException;
import com.nitin.invoicechecker.extract.Extractor;
import com.nitin.invoicechecker.service.InvoiceService;
import com.nitin.invoicechecker.service.InvoiceService.Assessment;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class InvoiceController {
    private final Extractor extractor;
    private final InvoiceService service;

    public InvoiceController(Extractor extractor, InvoiceService service) {
        this.extractor = extractor;
        this.service = service;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true);
    }

    @GetMapping("/api/config")
    public Map<String, Object> config() {
        return "none".equals(extractor.name())
                ? Map.of("extractor", "", "error", "No extractor configured. Set ANTHROPIC_API_KEY.")
                : Map.of("extractor", extractor.name());
    }

    @PostMapping("/api/extract")
    public ResponseEntity<Map<String, Object>> extract(@RequestParam(value = "file", required = false) MultipartFile file) throws IOException {
        if (file == null) {
            return error(HttpStatus.BAD_REQUEST, "No file uploaded.");
        }
        byte[] raw = file.getBytes();
        if (raw.length == 0) {
            return error(HttpStatus.BAD_REQUEST, "The file is empty.");
        }
        String fileHash = sha256(raw);
        Map<String, Object> data;
        try {
            data = extractor.extract(raw, file.getContentType(), file.getOriginalFilename() == null ? "upload" : file.getOriginalFilename());
        } catch (ExtractionException e) {
            return error(e.isUpstream() ? HttpStatus.BAD_GATEWAY : HttpStatus.BAD_REQUEST, e.getMessage());
        }
        Map<String, Object> body = assessmentBody(service.assess(data, fileHash));
        body.put("data", data);
        body.put("file_hash", fileHash);
        return ResponseEntity.ok(body);
    }

    /** Re-run the checks after the clerk edits a field. No AI call. */
    @PostMapping("/api/validate")
    public Map<String, Object> validate(@RequestBody Map<String, Object> body) {
        return assessmentBody(service.assess(dataOf(body), (String) body.get("file_hash")));
    }

    @PostMapping("/api/approve")
    public ResponseEntity<Map<String, Object>> approve(@RequestBody Map<String, Object> body) {
        Map<String, Object> data = dataOf(body);
        String fileHash = (String) body.get("file_hash");
        String approvedBy = body.get("approved_by") == null ? "" : body.get("approved_by").toString().trim();
        if (approvedBy.isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "Enter your name before approving.");
        }
        // Never trust the browser's idea of the status: re-check on the server, now.
        Assessment a = service.assess(data, fileHash);
        if ("do_not_approve".equals(a.status())) {
            return withAssessment(HttpStatus.CONFLICT, "This invoice is blocked and cannot be approved here. Escalate it.", a);
        }
        if ("needs_review".equals(a.status()) && !Boolean.TRUE.equals(body.get("acknowledged"))) {
            return withAssessment(HttpStatus.BAD_REQUEST, "Confirm that you have checked the flagged items.", a);
        }
        long id = service.approve(data, a.issues(), fileHash, approvedBy);
        Map<String, Object> out = assessmentBody(a);
        out.put("id", id);
        return ResponseEntity.ok(out);
    }

    @GetMapping("/api/approved")
    public List<Map<String, Object>> approved() {
        return service.recentlyApproved();
    }

    // ---- helpers ----

    @SuppressWarnings("unchecked")
    private static Map<String, Object> dataOf(Map<String, Object> body) {
        Object d = body.get("data");
        return d instanceof Map ? (Map<String, Object>) d : new HashMap<>();
    }

    private static Map<String, Object> assessmentBody(Assessment a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("issues", a.issues());
        m.put("status", a.status());
        m.put("status_text", a.statusText());
        return m;
    }

    private static ResponseEntity<Map<String, Object>> withAssessment(HttpStatus status, String message, Assessment a) {
        Map<String, Object> m = assessmentBody(a);
        m.put("error", message);
        return ResponseEntity.status(status).body(m);
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    private static String sha256(byte[] bytes) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
