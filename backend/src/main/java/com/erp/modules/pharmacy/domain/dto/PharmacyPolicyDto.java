package com.erp.modules.pharmacy.domain.dto;

import com.erp.modules.sales.domain.enums.PrescriptionAction;

/** The company's pharmacy rules, readable by any member (tills need them). */
public record PharmacyPolicyDto(
        PrescriptionAction prescriptionAction,
        boolean controlledSecondPerson) {
}
