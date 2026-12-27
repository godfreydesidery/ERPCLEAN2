package com.erp.modules.sales.service;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.TenancyScopeEnforcer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Checks the manager named as allowing an expired batch (ADR-0083). Same rules as
 * {@link DiscountAuthorisationGuard}: an active user of this tenant, not the person selling, who holds
 * the permission in the sale's company. Every refusal reads the same.
 */
@Component
public class ExpiredStockGuard {

    static final String PERMISSION = "SALES.EXPIRED.OVERRIDE";

    private static final Logger log = LoggerFactory.getLogger(ExpiredStockGuard.class);

    private final AppUserRepository users;
    private final PermissionResolver permissions;
    private final TenancyScopeEnforcer tenancy;

    public ExpiredStockGuard(AppUserRepository users, PermissionResolver permissions,
                             TenancyScopeEnforcer tenancy) {
        this.users = users;
        this.permissions = permissions;
        this.tenancy = tenancy;
    }

    /** The approving user's id; null when nobody was named. */
    Long authoriserId(Long companyId, String authoriserUid) {
        if (authoriserUid == null || authoriserUid.isBlank()) {
            return null;
        }
        RequestContext.Principal caller = RequestContext.get();
        AppUser manager = users.findByUid(authoriserUid.trim()).orElse(null);
        boolean accepted = manager != null && manager.isActive()
                && tenancy.isSameTenant(caller, manager.getOrganisationId())
                && !(caller != null && manager.getId().equals(caller.userId()))
                && permissions.hasPermission(new RequestContext.Principal(manager.getId(),
                        manager.getUsername(), manager.isRoot(), companyId,
                        caller != null ? caller.branchId() : null,
                        caller != null ? caller.ip() : null, manager.getOrganisationId()),
                        PERMISSION, System.currentTimeMillis());
        if (!accepted) {
            log.warn("Approval to sell expired stock not accepted (company {}).", companyId);
            throw new ConflictException("That approval was not accepted. Someone else who may approve "
                    + "the sale of expired stock must confirm it.");
        }
        return manager.getId();
    }
}
