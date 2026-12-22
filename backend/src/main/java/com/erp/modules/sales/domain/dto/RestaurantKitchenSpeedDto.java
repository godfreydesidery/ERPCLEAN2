package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Kitchen speed (RST-G27): how long items took from being sent to the kitchen or bar until they
 * were marked ready, per prep station and per day. Only items the station marked ready can be
 * timed; {@code linesSent − linesReady} were never marked (a station that does not use the ready
 * button shows no times at all).
 *
 * @param stations one per prep station ("No station" for items sent without one)
 * @param days     one per day the items were sent (company time zone), oldest first
 */
public record RestaurantKitchenSpeedDto(
        ReportCompanyHeaderDto company,
        String                 fromDate,
        String                 toDate,
        String                 branchName,
        List<Row>              stations,
        List<Row>              days,
        Row                    total,
        String                 generatedAt
) {

    /**
     * Minutes from sent to ready over the items marked ready; null when none were.
     *
     * @param label station name or the day (yyyy-MM-dd)
     */
    public record Row(
            String     label,
            long       linesSent,
            long       linesReady,
            BigDecimal avgMinutes,
            BigDecimal medianMinutes,
            BigDecimal maxMinutes
    ) {}
}
