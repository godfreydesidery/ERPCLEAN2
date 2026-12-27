package com.erp.modules.sales.service;

import com.erp.modules.products.domain.entity.Product;
import com.erp.modules.products.domain.enums.PriceSource;
import com.erp.modules.sales.domain.dto.BillExtra;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantSettings;
import com.erp.modules.sales.repository.RestaurantSettingsRepository;
import com.erp.platform.common.money.CurrencyMinorUnits;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The lines the server adds to an order's bill (ADR-0085 A-3), decided in one place so the quote, the
 * printed bill and the sale carry the same ones. Empty when nothing is set up, and the bill is then
 * exactly what it was before.
 */
@Component
class RestaurantCharges {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final RestaurantSettingsRepository settings;
    private final CurrencyMinorUnits minorUnits;
    private final RestaurantDeliveryStore deliveries;

    RestaurantCharges(RestaurantSettingsRepository settings, CurrencyMinorUnits minorUnits,
                      RestaurantDeliveryStore deliveries) {
        this.settings   = settings;
        this.minorUnits = minorUnits;
        this.deliveries = deliveries;
    }

    /** The branch's settings, or null when it never saved any. */
    RestaurantSettings settingsOf(Long companyId, Long branchId) {
        return settings.findByCompanyIdAndBranchId(companyId, branchId).orElse(null);
    }

    /**
     * What this order's bill carries besides the food: the service charge, or a delivery fee (C-4).
     *
     * @param foodGross what the food costs after discount, VAT included
     */
    List<BillExtra> forOrder(RestaurantOrder order, String currency, BigDecimal foodGross) {
        List<BillExtra> extras = new ArrayList<>(2);
        RestaurantSettings s = settingsOf(order.getCompanyId(), order.getBranchId());
        BigDecimal percent = percentFor(order, s);
        if (percent.signum() > 0) {
            BigDecimal charge = foodGross.multiply(percent)
                    .divide(HUNDRED, minorUnits.of(currency), RoundingMode.HALF_UP);
            if (charge.signum() > 0) {
                extras.add(new BillExtra(PriceSource.SERVICE_CHARGE, s.getServiceChargeProductId(),
                        charge));
            }
        }
        deliveries.feeLine(order, s, currency).ifPresent(extras::add);
        return extras;
    }

    /** What the charges of one kind come to on this bill; 0 when it carries none. */
    static BigDecimal amountOf(List<BillExtra> extras, PriceSource kind) {
        return extras.stream().filter(e -> e.kind() == kind).map(BillExtra::grossAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The charge items are added by the server; ordering one by hand would charge it twice. */
    void refuseOrderingByHand(RestaurantOrder order, Product product) {
        RestaurantSettings s = settingsOf(order.getCompanyId(), order.getBranchId());
        if (s == null) {
            return;
        }
        boolean charge = s.getServiceChargePercent().signum() > 0
                && product.getId().equals(s.getServiceChargeProductId());
        boolean fee = s.getDeliveryFeeAmount().signum() > 0
                && product.getId().equals(s.getDeliveryFeeProductId());
        if (charge || fee) {
            throw new IllegalArgumentException(product.getName()
                    + " is added to the bill automatically. It cannot be ordered.");
        }
    }

    /** The percentage this order is charged now; 0 when none applies or it was taken off. */
    static BigDecimal percentFor(RestaurantOrder order, RestaurantSettings s) {
        return order.isServiceChargeRemoved() ? BigDecimal.ZERO : percentByType(order, s);
    }

    /** The branch's percentage for this kind of order, whether or not it was taken off. */
    static BigDecimal percentByType(RestaurantOrder order, RestaurantSettings s) {
        if (s == null || s.getServiceChargeProductId() == null) {
            return BigDecimal.ZERO;
        }
        boolean applies = switch (order.getOrderType()) {
            case DINE_IN -> s.isServiceChargeDineIn();
            case TAKEAWAY -> s.isServiceChargeTakeaway();
            case DELIVERY -> false;
        };
        return applies ? s.getServiceChargePercent() : BigDecimal.ZERO;
    }
}
