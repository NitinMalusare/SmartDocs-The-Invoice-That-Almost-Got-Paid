package com.nitin.invoicechecker.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/** One invoice a clerk approved. Only approved invoices are compared against for duplicates. */
@Entity
@Table(name = "approved_invoice", indexes = {
        @Index(name = "idx_vendor", columnList = "vendorKey"),
        @Index(name = "idx_file", columnList = "fileHash")})
public class ApprovedInvoice {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String vendorKey;
    private String invoiceKey;
    private String invoiceKeyFuzzy;

    @Column(precision = 19, scale = 4)
    private BigDecimal total;

    private String invoiceDate;
    private String bankKey;
    private String fileHash;
    private String approvedBy;
    private Instant approvedAt;

    @Lob
    private String dataJson;

    @Lob
    private String issuesJson;

    protected ApprovedInvoice() {
    }

    public ApprovedInvoice(String vendorKey, String invoiceKey, String invoiceKeyFuzzy, BigDecimal total, String invoiceDate,
                           String bankKey, String fileHash, String approvedBy, Instant approvedAt, String dataJson, String issuesJson) {
        this.vendorKey = vendorKey;
        this.invoiceKey = invoiceKey;
        this.invoiceKeyFuzzy = invoiceKeyFuzzy;
        this.total = total;
        this.invoiceDate = invoiceDate;
        this.bankKey = bankKey;
        this.fileHash = fileHash;
        this.approvedBy = approvedBy;
        this.approvedAt = approvedAt;
        this.dataJson = dataJson;
        this.issuesJson = issuesJson;
    }

    public Long getId() {
        return id;
    }

    public String getVendorKey() {
        return vendorKey;
    }

    public String getInvoiceKey() {
        return invoiceKey;
    }

    public String getInvoiceKeyFuzzy() {
        return invoiceKeyFuzzy;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public String getInvoiceDate() {
        return invoiceDate;
    }

    public String getBankKey() {
        return bankKey;
    }

    public String getFileHash() {
        return fileHash;
    }

    public String getApprovedBy() {
        return approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public String getDataJson() {
        return dataJson;
    }

    public String getIssuesJson() {
        return issuesJson;
    }
}
