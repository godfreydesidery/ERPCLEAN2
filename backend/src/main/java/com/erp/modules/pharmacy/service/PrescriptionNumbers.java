package com.erp.modules.pharmacy.service;

import com.erp.modules.products.domain.entity.CodeSequence;
import com.erp.modules.products.repository.CodeSequenceRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Our own prescription numbers, {@code RX-0001} per company. */
@Component
public class PrescriptionNumbers {

    private static final String KIND = "PRESCRIPTION";

    private final CodeSequenceRepository sequences;

    public PrescriptionNumbers(CodeSequenceRepository sequences) {
        this.sequences = sequences;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String next(Long companyId) {
        CodeSequence seq = sequences.findByCompanyIdAndEntityKindForUpdate(companyId, KIND)
                .orElseGet(() -> sequences.saveAndFlush(new CodeSequence(companyId, KIND)));
        return "RX-" + String.format("%04d", seq.consumeNext());
    }
}
