package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.entity.JournalEntry;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of the go-live opening balances (G-52). */
@Service
@Transactional(readOnly = true)
public class OpeningBalanceLedgerImpl implements OpeningBalanceLedger {

    private final JournalEntryRepository entries;
    private final JournalLineRepository lines;

    public OpeningBalanceLedgerImpl(JournalEntryRepository entries, JournalLineRepository lines) {
        this.entries = entries;
        this.lines = lines;
    }

    @Override
    public Optional<LocalDate> openingTrialBalanceDate(Long companyId) {
        return entries.findFirstByCompanyIdAndSourceTypeAndSourceRefStartingWithOrderByIdDesc(
                        companyId, JournalSourceType.OPENING_BALANCE, TRIAL_BALANCE_REF_PREFIX)
                .map(JournalEntry::getPostingDate);
    }

    @Override
    public BigDecimal accountBalanceAsOf(Long companyId, Long accountId, LocalDate asOf) {
        BigDecimal b = lines.accountBalanceAsOf(companyId, accountId, asOf);
        return b == null ? BigDecimal.ZERO : b;
    }
}
