package com.studentunion.catalog.web.admin.listing;

import java.io.IOException;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.application.admin.listing.view.AdminListingFilter;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.infrastructure.admin.listing.AdminListingReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.export.AdminExportResponses;

@RestController
class ListingExportController {
    private final AdminListingReader reads;
    private final AdminExportResponses exports;

    ListingExportController(AdminListingReader reads, AdminExportResponses exports) {
        this.reads = reads;
        this.exports = exports;
    }

    @GetMapping(value = "/api/v1/admin/listings/export", produces = {AdminExportResponses.CSV,
            AdminExportResponses.XLSX})
    @Operation(summary = "导出车库档案治理摘要")
    void exportAdminListings(@RequestParam @Nullable String cityCode, @RequestParam @Nullable UUID districtId,
            @RequestParam @Nullable PublishStatus publishStatus,
            @RequestParam @Nullable ComplianceStatus complianceStatus,
            @RequestParam @Nullable AvailabilityStatus availabilityStatus, @RequestParam @Nullable String q,
            @RequestParam(defaultValue = "csv") String format, HttpServletResponse response) throws IOException {
        CityCode city = cityCode == null ? null : new CityCode(cityCode);
        var filter = new AdminListingFilter(city, districtId, publishStatus, complianceStatus, availabilityStatus, q);
        exports.send(response, CatalogAudit.MODULE, "listings", format, limit -> reads.export(filter, limit));
    }
}
