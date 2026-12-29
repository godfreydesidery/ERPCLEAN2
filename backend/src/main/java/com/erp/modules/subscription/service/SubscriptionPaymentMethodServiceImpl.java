package com.erp.modules.subscription.service;

import com.erp.modules.subscription.domain.dto.PaymentMethodDto;
import com.erp.modules.subscription.domain.dto.SavePaymentMethodRequest;
import com.erp.modules.subscription.domain.entity.SubscriptionPaymentMethod;
import com.erp.modules.subscription.repository.SubscriptionPaymentMethodRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SubscriptionPaymentMethodServiceImpl implements SubscriptionPaymentMethodService {

    private final SubscriptionPaymentMethodRepository methods;
    private final AuditService audit;

    public SubscriptionPaymentMethodServiceImpl(SubscriptionPaymentMethodRepository methods,
                                                AuditService audit) {
        this.methods = methods;
        this.audit = audit;
    }

    @Override
    public List<PaymentMethodDto> list() {
        requireOperator();
        return methods.findAllByOrderBySortOrderAscIdAsc().stream()
                .map(SubscriptionPaymentMethodServiceImpl::toDto).toList();
    }

    @Override
    @Transactional
    public PaymentMethodDto create(SavePaymentMethodRequest request) {
        Long actor = requireOperator();
        return save(new SubscriptionPaymentMethod(actor), request, "none", actor);
    }

    @Override
    @Transactional
    public PaymentMethodDto update(String uid, SavePaymentMethodRequest request) {
        Long actor = requireOperator();
        SubscriptionPaymentMethod method = methods.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("Payment method not found."));
        return save(method, request, describe(method), actor);
    }

    @Override
    public List<PaymentMethodDto> active() {
        return methods.findByActiveTrueOrderBySortOrderAscIdAsc().stream()
                .map(SubscriptionPaymentMethodServiceImpl::toDto).toList();
    }

    /** Audited with the old and new number: a changed account number redirects tenants' money. */
    private PaymentMethodDto save(SubscriptionPaymentMethod method, SavePaymentMethodRequest r,
                                  String before, Long actor) {
        method.change(r.kind(), r.providerName().strip(), r.accountName().strip(),
                r.accountNo().strip(), text(r.bankBranch()), upper(r.swiftBic()),
                upper(r.currencyCode()), text(r.instructions()), r.sortOrder(), r.active(), actor);
        SubscriptionPaymentMethod saved = methods.saveAndFlush(method);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("before", before);
        detail.put("after", describe(saved));
        audit.record(AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_PAYMENT_METHOD_CHANGE,
                "subscription_payment_methods", saved.getId(), saved.getUid()).detail(detail));
        return toDto(saved);
    }

    private static String describe(SubscriptionPaymentMethod m) {
        return m.getKind() + " " + m.getProviderName() + " " + m.getAccountNo() + " ("
                + m.getAccountName() + ")" + (m.isActive() ? "" : " off");
    }

    private static PaymentMethodDto toDto(SubscriptionPaymentMethod m) {
        return new PaymentMethodDto(m.getUid(), m.getKind().name(), m.getProviderName(),
                m.getAccountName(), m.getAccountNo(), m.getBankBranch(), m.getSwiftBic(),
                m.getCurrencyCode(), m.getInstructions(), m.getSortOrder(), m.isActive());
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String upper(String value) {
        String text = text(value);
        return text == null ? null : text.toUpperCase(Locale.ROOT);
    }

    /** NOT FOUND rather than FORBIDDEN for a non-root caller, as in the rest of billing. */
    private static Long requireOperator() {
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || !caller.root()) {
            throw new NotFoundException("Not found.");
        }
        return caller.userId();
    }
}
