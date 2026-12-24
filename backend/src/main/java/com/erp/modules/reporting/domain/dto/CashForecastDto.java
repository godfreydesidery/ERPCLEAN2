package com.erp.modules.reporting.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Forward cash forecast by week (G-60, PG-14, PF-09). <b>An estimate</b>, built only from what the
 * system already holds: today's cash and bank balance in the ledger, customer invoices by due date,
 * supplier bills by due date, payroll runs (scheduled, or projected from the last run) and active
 * standing orders. Nothing is stored.
 *
 * @param estimate       always true — the screen and the export say so
 * @param startDate      the company's today; week 1 starts here
 * @param openingCash    cash and bank balance in the general ledger at the start date
 * @param lowestClosing  the lowest week-end balance in the horizon
 * @param lowestWeekEnd  the week-end date it falls on
 * @param inputs         every figure the forecast was built from, included or for context
 * @param notIncluded    what an owner might expect but the forecast does not contain
 */
public record CashForecastDto(
        StatementHeaderDto         header,
        boolean                    estimate,
        LocalDate                  startDate,
        int                        weeks,
        BigDecimal                 openingCash,
        List<CashForecastWeekDto>  weekRows,
        BigDecimal                 totalReceipts,
        BigDecimal                 totalPayments,
        BigDecimal                 closingCash,
        BigDecimal                 lowestClosing,
        LocalDate                  lowestWeekEnd,
        List<CashForecastInputDto> inputs,
        List<String>               notIncluded
) {}
