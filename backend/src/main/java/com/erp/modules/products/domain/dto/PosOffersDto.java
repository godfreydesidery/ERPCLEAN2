package com.erp.modules.products.domain.dto;

import java.util.List;

/**
 * What a till downloads to price offers without internet (ADR-0086). {@code timeZone} is the
 * company's zone; dates and hours are in it.
 */
public record PosOffersDto(boolean offersEnabled, int offersVersion, String timeZone,
                           String currency, List<PosOfferDto> offers) {
}
