package com.erp.api;

import com.erp.modules.sales.domain.dto.AdjustPointsRequest;
import com.erp.modules.sales.domain.dto.CustomerPointsDto;
import com.erp.modules.sales.domain.dto.RewardsSettingsDto;
import com.erp.modules.sales.service.RewardsService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Points and voucher settings, and customers' points (ADR-0086). */
@RestController
@RequestMapping("/api/v1/customer-rewards")
public class CustomerRewardsController {

    private final RewardsService rewards;

    public CustomerRewardsController(RewardsService rewards) {
        this.rewards = rewards;
    }

    @GetMapping("/settings")
    @PreAuthorize("hasPermission('CUSTOMER.POINTS.MANAGE')")
    public RewardsSettingsDto settings(@RequestParam String companyUid) {
        return rewards.settings(companyUid);
    }

    @PutMapping("/settings")
    @PreAuthorize("hasPermission('CUSTOMER.POINTS.MANAGE')")
    public RewardsSettingsDto save(@RequestParam String companyUid,
                                   @RequestBody RewardsSettingsDto body) {
        return rewards.saveSettings(companyUid, body);
    }

    @GetMapping("/customers/uid/{customerUid}/points")
    @PreAuthorize("hasPermission('CUSTOMER.VIEW')")
    public CustomerPointsDto points(@PathVariable String customerUid) {
        return rewards.points(customerUid);
    }

    @PostMapping("/customers/uid/{customerUid}/points")
    @PreAuthorize("hasPermission('CUSTOMER.POINTS.MANAGE')")
    public CustomerPointsDto adjust(@PathVariable String customerUid,
                                    @Valid @RequestBody AdjustPointsRequest req) {
        return rewards.adjust(customerUid, req);
    }
}
