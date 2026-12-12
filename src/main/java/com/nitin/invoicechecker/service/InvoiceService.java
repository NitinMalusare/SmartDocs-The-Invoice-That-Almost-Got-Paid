package com.nitin.invoicechecker.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nitin.invoicechecker.core.ApprovedRecord;
import com.nitin.invoicechecker.core.DuplicateChecker;
import com.nitin.invoicechecker.core.Issue;
import com.nitin.invoicechecker.core.Keys;
import com.nitin.invoicechecker.core.Validator;
import com.nitin.invoicechecker.persistence.ApprovedInvoice;
import com.nitin.invoicechecker.persistence.ApprovedInvoiceRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Glue between the pure checking logic (core) and the database. */
@Service
public class InvoiceService {
    public static final Map<String, String> STATUS_TEXT = Map.of(
            "safe", "All automatic checks passed",
            "needs_review", "Needs a human look",
            "do_not_approve", "Do not approve");

    public record Assessment(List<Issue> issues, String status, String statusText) {
    }

    private final ApprovedInvoiceRepository repo;
    private final ObjectMapper mapper;
    private final String pinnedToday;

    public InvoiceService(ApprovedInvoiceRepository repo, ObjectMapper mapper, @Value("${invoice.today:}") String pinnedToday) {
        this.repo = repo;
        this.mapper = mapper;
        this.pinnedToday = pinnedToday;
    }

    /** INVOICE_TODAY pins "today" so the fixed-date sample invoices stay testable in future years. */
    private LocalDate today() {
        return pinnedToday == null || pinnedToday.isBlank() ? LocalDate.now() : LocalDate.parse(pinnedToday);
    }

    @Transactional(readOnly = true)
    public Assessment assess(Map<String, Object> data, String fileHash) {
        List<Issue> issues = new ArrayList<>(Validator.validate(data, today()));

        Optional<ApprovedRecord> sameFile = fileHash == null ? Optional.empty()
                : repo.findFirstByFileHash(fileHash).map(InvoiceService::toRecord);
        String vendor = Keys.vendorKey(asString(data.get("vendor_name")));
        List<ApprovedRecord> sameVendor = vendor.isEmpty() ? List.of()
                : repo.findByVendorKey(vendor).stream().map(InvoiceService::toRecord).toList();
        issues.addAll(DuplicateChecker.check(data, sameFile, sameVendor));

        String status = Validator.triage(issues);
        return new Assessment(issues, status, STATUS_TEXT.get(status));
    }

    @Transactional
    public long approve(Map<String, Object> data, List<Issue> issues, String fileHash, String approvedBy) {
        try {
            ApprovedInvoice row = new ApprovedInvoice(
                    Keys.vendorKey(asString(data.get("vendor_name"))),
                    Keys.invoiceKey(asString(data.get("invoice_number"))),
                    Keys.invoiceKeyFuzzy(asString(data.get("invoice_number"))),
                    Validator.money(data.get("total")),
                    asString(data.get("invoice_date")),
                    Keys.bankKey(asString(data.get("bank_details"))),
                    fileHash,
                    approvedBy,
                    Instant.now(),
                    mapper.writeValueAsString(data),
                    mapper.writeValueAsString(issues));
            return repo.save(row).getId();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the invoice", e);
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> recentlyApproved() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ApprovedInvoice r : repo.findTop50ByOrderByIdDesc()) {
            Map<String, Object> data = readMap(r.getDataJson());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", r.getId());
            row.put("approved_at", r.getApprovedAt().toString());
            row.put("approved_by", r.getApprovedBy());
            row.put("vendor_name", data.get("vendor_name"));
            row.put("invoice_number", data.get("invoice_number"));
            row.put("total", data.get("total"));
            row.put("currency", data.get("currency"));
            out.add(row);
        }
        return out;
    }

    private Map<String, Object> readMap(String json) {
        try {
            return mapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    private static ApprovedRecord toRecord(ApprovedInvoice r) {
        return new ApprovedRecord(r.getVendorKey(), r.getInvoiceKey(), r.getInvoiceKeyFuzzy(), r.getTotal(), r.getInvoiceDate(),
                r.getBankKey(), r.getApprovedAt().atZone(ZoneOffset.UTC).toLocalDate().toString(), r.getApprovedBy());
    }

    private static String asString(Object o) {
        return o == null ? null : o.toString();
    }
}
