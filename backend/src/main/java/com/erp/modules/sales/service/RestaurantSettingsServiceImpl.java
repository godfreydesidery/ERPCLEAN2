package com.erp.modules.sales.service;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.sales.domain.dto.RestaurantSettingsDto;
import com.erp.modules.sales.domain.dto.UpdateRestaurantSettingsRequest;
import com.erp.modules.sales.domain.entity.RestaurantSettings;
import com.erp.modules.sales.repository.RestaurantSettingsRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RestaurantSettingsServiceImpl implements RestaurantSettingsService {

    /** The same ceiling as the check on the table. */
    private static final BigDecimal MAX_PERCENT = new BigDecimal("30");

    /** The same limits as the check on the table (V154). */
    private static final int MIN_CLEAR_MINUTES = 5;
    private static final int MAX_CLEAR_MINUTES = 1440;

    private final RestaurantSettingsRepository settings;
    private final ProductRepository products;
    private final RestaurantScope scope;
    private final AuditService audit;

    public RestaurantSettingsServiceImpl(RestaurantSettingsRepository settings,
                                         ProductRepository products, RestaurantScope scope,
                                         AuditService audit) {
        this.settings = settings;
        this.products = products;
        this.scope    = scope;
        this.audit    = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public RestaurantSettingsDto get(String branchUid) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(branchUid);
        return toDto(settings.findByCompanyIdAndBranchId(companyId, branchId)
                .orElseGet(() -> new RestaurantSettings(companyId, branchId, null)));
    }

    @Override
    public RestaurantSettingsDto update(String branchUid, UpdateRestaurantSettingsRequest req) {
        Long companyId = scope.companyId();
        Long branchId = scope.branchId(branchUid);
        RestaurantSettings row = settings.findByCompanyIdAndBranchId(companyId, branchId)
                .orElseGet(() -> new RestaurantSettings(companyId, branchId, scope.actorId()));

        if (req.serviceChargePercent() != null) {
            BigDecimal percent = req.serviceChargePercent();
            if (percent.signum() < 0 || percent.compareTo(MAX_PERCENT) > 0) {
                throw new IllegalArgumentException(
                        "The service charge must be between 0 and 30 percent.");
            }
            if (percent.stripTrailingZeros().scale() > 2) {
                throw new IllegalArgumentException(
                        "The service charge can have at most two decimal places.");
            }
            row.setServiceChargePercent(percent);
        }
        if (req.serviceChargeDineIn() != null) {
            row.setServiceChargeDineIn(req.serviceChargeDineIn());
        }
        if (req.serviceChargeTakeaway() != null) {
            row.setServiceChargeTakeaway(req.serviceChargeTakeaway());
        }
        if (req.serviceChargeProductUid() != null) {
            row.setServiceChargeProductId(productId(companyId, req.serviceChargeProductUid()));
        }
        if (req.deliveryFeeAmount() != null) {
            if (req.deliveryFeeAmount().signum() < 0) {
                throw new IllegalArgumentException("The delivery fee cannot be less than zero.");
            }
            row.setDeliveryFeeAmount(req.deliveryFeeAmount());
        }
        if (req.deliveryFeeProductUid() != null) {
            row.setDeliveryFeeProductId(productId(companyId, req.deliveryFeeProductUid()));
        }
        if (req.kitchenPaidClearMinutes() != null) {
            int minutes = req.kitchenPaidClearMinutes();
            if (minutes != 0 && (minutes < MIN_CLEAR_MINUTES || minutes > MAX_CLEAR_MINUTES)) {
                throw new IllegalArgumentException("The time a paid order stays on the kitchen screen"
                        + " must be between 5 and 1440 minutes.");
            }
            row.setKitchenPaidClearMinutes(minutes == 0 ? null : minutes);
        }
        if (row.getServiceChargePercent().signum() > 0 && row.getServiceChargeProductId() == null) {
            throw new IllegalArgumentException(
                    "Choose the service item the service charge is sold as.");
        }
        if (row.getDeliveryFeeAmount().signum() > 0 && row.getDeliveryFeeProductId() == null) {
            throw new IllegalArgumentException(
                    "Choose the service item the delivery fee is sold as.");
        }
        row.setUpdatedAt(Instant.now());
        row.setUpdatedBy(scope.actorId());
        try {
            row = settings.saveAndFlush(row);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    "Someone else has just saved these settings. Open them again, then try once more.");
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("serviceChargePercent", row.getServiceChargePercent().toPlainString());
        detail.put("dineIn", String.valueOf(row.isServiceChargeDineIn()));
        detail.put("takeaway", String.valueOf(row.isServiceChargeTakeaway()));
        detail.put("serviceChargeProductId", String.valueOf(row.getServiceChargeProductId()));
        detail.put("deliveryFee", row.getDeliveryFeeAmount().toPlainString());
        detail.put("deliveryFeeProductId", String.valueOf(row.getDeliveryFeeProductId()));
        detail.put("kitchenPaidClearMinutes", String.valueOf(row.getKitchenPaidClearMinutes()));
        audit.record(AuditEvent.of(AuditActions.RESTAURANT_SETTINGS_UPDATE, "restaurant_settings",
                row.getId(), row.getUid()).detail(detail));
        return toDto(row);
    }

    /** An active service item of this company that is not kept in stock and has a selling unit. */
    private Long productId(Long companyId, String uid) {
        if (uid.isBlank()) {
            return null;
        }
        Product p = products.findByCompanyIdAndUid(companyId, uid.trim())
                .orElseThrow(() -> new NotFoundException("This item was not found."));
        if (p.getType() != ProductType.SERVICE || p.isStockable()) {
            throw new IllegalArgumentException(p.getName()
                    + " is kept in stock. Choose a service item instead.");
        }
        if (p.getStatus() != MasterStatus.ACTIVE || !p.isSellable()) {
            throw new IllegalArgumentException(p.getName() + " is not for sale.");
        }
        if (p.getBaseUnit() == null) {
            throw new IllegalArgumentException(p.getName() + " has no selling unit. Give it one first.");
        }
        return p.getId();
    }

    private RestaurantSettingsDto toDto(RestaurantSettings s) {
        Product charge = product(s.getCompanyId(), s.getServiceChargeProductId());
        Product fee = product(s.getCompanyId(), s.getDeliveryFeeProductId());
        return new RestaurantSettingsDto(s.getServiceChargePercent(), s.isServiceChargeDineIn(),
                s.isServiceChargeTakeaway(),
                charge == null ? null : charge.getUid(), charge == null ? null : charge.getName(),
                s.getDeliveryFeeAmount(),
                fee == null ? null : fee.getUid(), fee == null ? null : fee.getName(),
                s.getKitchenPaidClearMinutes());
    }

    private Product product(Long companyId, Long id) {
        return id == null ? null : products.findByCompanyIdAndId(companyId, id).orElse(null);
    }
}
