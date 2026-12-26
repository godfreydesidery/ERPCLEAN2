package com.erp.modules.products.service;

import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.products.domain.dto.BarcodeSymbologyRuleDto;
import com.erp.modules.products.domain.dto.CreateBarcodeSymbologyRuleRequest;
import com.erp.modules.products.domain.dto.EmbeddedBarcodeDecode;
import com.erp.modules.products.domain.dto.UpdateBarcodeSymbologyRuleRequest;
import com.erp.modules.products.domain.entity.BarcodeSymbologyRule;
import com.erp.modules.products.repository.BarcodeSymbologyRuleRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Barcode symbology rule administration + embedded-barcode decode hot path (ADR-0044 D-1a / BR-9).
 *
 * <p>Decode algorithm: find the first ACTIVE rule (lowest priority value) whose
 * {@code prefix} is a leading substring of the scanned barcode AND whose offsets fit within
 * the barcode's length. Extracts two substrings by 0-based offset/length, parses the value
 * integer, then scales by {@code 10^(-valueDecimals)}.
 */
@Service
@Transactional
public class BarcodeSymbologyRuleServiceImpl implements BarcodeSymbologyRuleService {

    /** The longest barcode a product can carry. */
    private static final int MAX_LABEL_LENGTH = 64;

    /** The most digits that always fit the number {@link #decode} reads. */
    private static final int MAX_VALUE_LENGTH = 18;

    private final BarcodeSymbologyRuleRepository rules;
    private final CompanyRepository companies;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;

    public BarcodeSymbologyRuleServiceImpl(BarcodeSymbologyRuleRepository rules,
                                           CompanyRepository companies,
                                           ScopeGuard scopeGuard,
                                           AuditService audit) {
        this.rules = rules;
        this.companies = companies;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
    }

    // -------------------------------------------------------------------------
    // CRUD
    // -------------------------------------------------------------------------

    @Override
    public BarcodeSymbologyRuleDto create(CreateBarcodeSymbologyRuleRequest req) {
        Long companyId = resolveCompanyId(req.companyUid());
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        assertReadable(req.prefix(), req.itemCodeStart(), req.itemCodeLength(),
                req.valueStart(), req.valueLength(), req.valueDecimals());

        if (rules.findByCompanyIdAndCode(companyId, req.code()).isPresent()) {
            throw new ConflictException(
                    "A scale label with the code " + req.code() + " already exists. Use another code.");
        }

        BarcodeSymbologyRule rule = new BarcodeSymbologyRule(
                companyId,
                req.code(),
                req.name(),
                req.prefix(),
                req.valueKind(),
                req.itemCodeStart(),
                req.itemCodeLength(),
                req.valueStart(),
                req.valueLength(),
                req.valueDecimals(),
                req.itemMatch(),
                req.priority(),
                actorId());

        if (req.checkDigitMode() != null) {
            rule.setCheckDigitMode(req.checkDigitMode());
        }

        BarcodeSymbologyRule saved = rules.save(rule);
        audit.record(AuditEvent.of(AuditActions.SYMBOLOGY_RULE_CREATE,
                        "barcode_symbology_rules", saved.getId(), saved.getUid())
                .detail(Map.of("code", saved.getCode(), "prefix", saved.getPrefix(),
                        "valueKind", saved.getValueKind().name())));
        return BarcodeSymbologyRuleDto.from(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public BarcodeSymbologyRuleDto getByUid(String uid) {
        BarcodeSymbologyRule rule = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), rule.getCompanyId());
        return BarcodeSymbologyRuleDto.from(rule);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BarcodeSymbologyRuleDto> listByCompany(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return rules.findByCompanyIdAndStatusOrderByPriorityAsc(companyId, MasterStatus.ACTIVE)
                .stream()
                .map(BarcodeSymbologyRuleDto::from)
                .toList();
    }

    @Override
    public BarcodeSymbologyRuleDto updateByUid(String uid, UpdateBarcodeSymbologyRuleRequest req) {
        BarcodeSymbologyRule rule = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), rule.getCompanyId());

        assertReadable(req.prefix(), req.itemCodeStart(), req.itemCodeLength(),
                req.valueStart(), req.valueLength(), req.valueDecimals());

        rule.setName(req.name());
        rule.setPrefix(req.prefix());
        rule.setValueKind(req.valueKind());
        rule.setItemCodeStart(req.itemCodeStart());
        rule.setItemCodeLength(req.itemCodeLength());
        rule.setValueStart(req.valueStart());
        rule.setValueLength(req.valueLength());
        rule.setValueDecimals(req.valueDecimals());
        rule.setItemMatch(req.itemMatch());
        rule.setCheckDigitMode(req.checkDigitMode());
        rule.setPriority(req.priority());
        rule.setUpdatedAt(Instant.now());
        rule.setUpdatedBy(actorId());

        audit.record(AuditEvent.of(AuditActions.SYMBOLOGY_RULE_UPDATE,
                "barcode_symbology_rules", rule.getId(), rule.getUid()));
        return BarcodeSymbologyRuleDto.from(rule);
    }

    @Override
    public void archiveByUid(String uid) {
        BarcodeSymbologyRule rule = require(uid);
        scopeGuard.assertCanActIn(RequestContext.get(), rule.getCompanyId());
        rule.setStatus(MasterStatus.ARCHIVED);
        rule.setUpdatedAt(Instant.now());
        rule.setUpdatedBy(actorId());
        audit.record(AuditEvent.of(AuditActions.SYMBOLOGY_RULE_ARCHIVE,
                "barcode_symbology_rules", rule.getId(), rule.getUid()));
    }

    // -------------------------------------------------------------------------
    // Decode hot path
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Optional<EmbeddedBarcodeDecode> decode(Long companyId, String barcode) {
        if (barcode == null || barcode.isEmpty()) {
            return Optional.empty();
        }
        List<BarcodeSymbologyRule> activeRules =
                rules.findByCompanyIdAndStatusOrderByPriorityAsc(companyId, MasterStatus.ACTIVE);

        for (BarcodeSymbologyRule rule : activeRules) {
            if (!barcode.startsWith(rule.getPrefix())) {
                continue;
            }

            int itemEnd = rule.getItemCodeStart() + rule.getItemCodeLength();
            int valueEnd = rule.getValueStart() + rule.getValueLength();
            if (itemEnd > barcode.length() || valueEnd > barcode.length()) {
                // barcode too short for this rule — try next
                continue;
            }

            String itemCode = barcode.substring(rule.getItemCodeStart(), itemEnd);
            String rawValueStr = barcode.substring(rule.getValueStart(), valueEnd);

            long rawInt;
            try {
                rawInt = Long.parseLong(rawValueStr);
            } catch (NumberFormatException e) {
                // non-numeric embedded field — rule doesn't apply
                continue;
            }

            BigDecimal decoded = BigDecimal.valueOf(rawInt)
                    .scaleByPowerOfTen(-rule.getValueDecimals());

            return Optional.of(new EmbeddedBarcodeDecode(itemCode, rule.getValueKind(), decoded));
        }
        return Optional.empty();
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /**
     * Refuses a layout that could never read a label correctly. The item code may include the
     * leading digits (some shops store "2101234" as the item's barcode), but the weight or price may
     * overlap neither: a digit cannot be both.
     */
    private static void assertReadable(String prefix, int itemStart, int itemLength,
                                       int valueStart, int valueLength, int decimals) {
        if (itemStart + itemLength > MAX_LABEL_LENGTH || valueStart + valueLength > MAX_LABEL_LENGTH) {
            throw new IllegalArgumentException("A label can have at most " + MAX_LABEL_LENGTH
                    + " digits. Check where the item code and the weight or price are.");
        }
        if (itemStart < valueStart + valueLength && valueStart < itemStart + itemLength) {
            throw new IllegalArgumentException("The item code and the weight or price use the same"
                    + " digits of the label. Give each its own digits.");
        }
        if (valueStart < prefix.length()) {
            throw new IllegalArgumentException("The weight or price starts inside the first digits"
                    + " that identify the label. Start it after them.");
        }
        if (valueLength > MAX_VALUE_LENGTH) {
            throw new IllegalArgumentException("The weight or price can have at most "
                    + MAX_VALUE_LENGTH + " digits.");
        }
        if (decimals > valueLength) {
            throw new IllegalArgumentException("The weight or price cannot have more decimal places"
                    + " than it has digits.");
        }
    }

    private BarcodeSymbologyRule require(String uid) {
        return Lookups.orNotFound(rules.findByUid(uid), "BarcodeSymbologyRule", uid);
    }

    private Long resolveCompanyId(String companyUid) {
        return companies.findByUid(companyUid)
                .map(c -> c.getId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
    }

    private Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
