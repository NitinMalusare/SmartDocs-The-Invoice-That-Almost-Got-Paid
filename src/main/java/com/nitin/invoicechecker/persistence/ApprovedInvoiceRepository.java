package com.nitin.invoicechecker.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovedInvoiceRepository extends JpaRepository<ApprovedInvoice, Long> {

    List<ApprovedInvoice> findByVendorKey(String vendorKey);

    Optional<ApprovedInvoice> findFirstByFileHash(String fileHash);

    List<ApprovedInvoice> findTop50ByOrderByIdDesc();
}
