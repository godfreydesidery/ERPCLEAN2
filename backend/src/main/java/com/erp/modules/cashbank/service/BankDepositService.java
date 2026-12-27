package com.erp.modules.cashbank.service;

import com.erp.modules.cashbank.domain.dto.BankDepositDto;
import com.erp.modules.cashbank.domain.dto.DepositSessionDto;
import com.erp.modules.cashbank.domain.dto.RecordBankDepositRequest;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Cash taken to the bank, with its slip and the shifts it came from (ADR-0084 A-10). */
public interface BankDepositService {

    /** Records the deposit, its shifts and the cash transfer together, or nothing. */
    BankDepositDto record(RecordBankDepositRequest request);

    /** Newest first; branch and dates optional. */
    Page<BankDepositDto> list(Long companyId, Long branchId, LocalDate from, LocalDate to,
                              Pageable pageable);

    BankDepositDto getByUid(String uid);

    /** The newest closed shifts that are in no deposit yet. */
    List<DepositSessionDto> openSessions(Long companyId, Long branchId);
}
