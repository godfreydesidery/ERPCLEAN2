package com.erp.modules.iam.service;

import com.erp.modules.iam.domain.dto.DutyConflictDto;
import com.erp.modules.iam.domain.enums.DutyConflict;
import com.erp.modules.iam.repository.UserRoleRepository;
import com.erp.modules.iam.repository.UserRoleRepository.PermissionHolder;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.security.CompanyTenantIndex;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DutyConflictServiceImpl implements DutyConflictService {

    private final UserRoleRepository userRoles;
    private final SubscriptionGate   subscriptions;
    private final CompanyTenantIndex tenants;
    private final ScopeGuard         scopeGuard;

    public DutyConflictServiceImpl(UserRoleRepository userRoles, SubscriptionGate subscriptions,
                                   CompanyTenantIndex tenants, ScopeGuard scopeGuard) {
        this.userRoles     = userRoles;
        this.subscriptions = subscriptions;
        this.tenants       = tenants;
        this.scopeGuard    = scopeGuard;
    }

    @Override
    public List<DutyConflictDto> find(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Long tenant = tenants.organisationOf(companyId);
        // A permission outside the tenant's plan does nothing (PermissionResolver), so it is no conflict.
        Set<String> codes = Arrays.stream(DutyConflict.values())
                .flatMap(c -> Stream.of(c.getPermissionA(), c.getPermissionB()))
                .filter(code -> subscriptions.permits(tenant, code))
                .collect(Collectors.toSet());

        Map<String, List<PermissionHolder>> byUser = userRoles.findPermissionHolders(companyId, codes).stream()
                .collect(Collectors.groupingBy(PermissionHolder::getUserUid, LinkedHashMap::new,
                        Collectors.toList()));
        List<DutyConflictDto> found = new ArrayList<>();
        for (List<PermissionHolder> held : byUser.values()) {
            Map<String, Set<String>> rolesByCode = held.stream().collect(Collectors.groupingBy(
                    PermissionHolder::getPermissionCode,
                    Collectors.mapping(PermissionHolder::getRoleName, Collectors.toSet())));
            PermissionHolder user = held.get(0);
            for (DutyConflict c : DutyConflict.values()) {
                Set<String> a = rolesByCode.get(c.getPermissionA());
                Set<String> b = rolesByCode.get(c.getPermissionB());
                if (a != null && b != null) {
                    Set<String> via = new TreeSet<>(a);
                    via.addAll(b);
                    found.add(new DutyConflictDto(user.getUserUid(), user.getUsername(),
                            user.getDisplayName(), c.name(), c.getTitle(), c.getPermissionA(),
                            c.getPermissionB(), List.copyOf(via)));
                }
            }
        }
        return found;
    }
}
