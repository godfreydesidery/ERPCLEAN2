package com.erp.modules.subscription.service;

import com.erp.modules.subscription.domain.dto.SaveSmsBundleRequest;
import com.erp.modules.subscription.domain.dto.SmsBundleDto;
import com.erp.modules.subscription.domain.entity.SmsBundle;
import com.erp.modules.subscription.repository.SmsBundleRepository;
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
public class SmsBundleServiceImpl implements SmsBundleService {

    private final SmsBundleRepository bundles;
    private final AuditService audit;

    public SmsBundleServiceImpl(SmsBundleRepository bundles, AuditService audit) {
        this.bundles = bundles;
        this.audit = audit;
    }

    @Override
    public List<SmsBundleDto> list() {
        requireOperator();
        return bundles.findAllByOrderByMessagesAscIdAsc().stream()
                .map(SmsBundleServiceImpl::toDto).toList();
    }

    @Override
    @Transactional
    public SmsBundleDto create(SaveSmsBundleRequest request) {
        Long actor = requireOperator();
        return save(new SmsBundle(actor), request, "none", actor);
    }

    @Override
    @Transactional
    public SmsBundleDto update(String uid, SaveSmsBundleRequest request) {
        Long actor = requireOperator();
        SmsBundle bundle = bundles.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("SMS bundle not found."));
        return save(bundle, request, describe(bundle), actor);
    }

    @Override
    public List<SmsBundleDto> active() {
        return bundles.findByActiveTrueOrderByMessagesAscIdAsc().stream()
                .map(SmsBundleServiceImpl::toDto).toList();
    }

    private SmsBundleDto save(SmsBundle bundle, SaveSmsBundleRequest r, String before, Long actor) {
        bundle.change(r.name().strip(), r.messages(), r.price(),
                r.currencyCode().toUpperCase(Locale.ROOT), r.active(), actor);
        SmsBundle saved = bundles.saveAndFlush(bundle);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("before", before);
        detail.put("after", describe(saved));
        audit.record(AuditEvent.of(AuditActions.ORG_SUBSCRIPTION_SMS_BUNDLE_CHANGE, "sms_bundles",
                saved.getId(), saved.getUid()).detail(detail));
        return toDto(saved);
    }

    private static String describe(SmsBundle b) {
        return b.getName() + ": " + b.getMessages() + " for " + b.getCurrencyCode() + " "
                + b.getPrice().toPlainString() + (b.isActive() ? "" : " off");
    }

    private static SmsBundleDto toDto(SmsBundle b) {
        return new SmsBundleDto(b.getUid(), b.getName(), b.getMessages(), b.getPrice(),
                b.getCurrencyCode(), b.isActive());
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
