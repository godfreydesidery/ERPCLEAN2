package com.erp.api;

import com.erp.modules.sales.domain.dto.MobileTillStatusDto;
import com.erp.modules.sales.domain.dto.OpenMobileTillSessionRequest;
import com.erp.modules.sales.service.MobileTillService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The caller's own phone till for Mobile POS in the OrbixHQ app (ADR-0074 D-3). Both endpoints act
 * on the signed-in user at their current branch only; the sale itself goes through the ordinary
 * {@code POST /api/v1/pos/sales}.
 */
@RestController
@RequestMapping("/api/v1/pos/mobile-till")
public class MobileTillController {

    private final MobileTillService mobileTills;

    public MobileTillController(MobileTillService mobileTills) {
        this.mobileTills = mobileTills;
    }

    /** Can I sell, and with which defaults? Changes nothing. */
    @GetMapping
    @PreAuthorize("@perm.has('POS.SALE.CREATE')")
    public MobileTillStatusDto status() {
        return mobileTills.status();
    }

    /** Find or create my phone till here and open its shift (idempotent). */
    @PostMapping("/session")
    @PreAuthorize("@perm.has('POS.SALE.CREATE')")
    public MobileTillStatusDto openSession(
            @Valid @RequestBody(required = false) OpenMobileTillSessionRequest request) {
        return mobileTills.openSession(request);
    }
}
