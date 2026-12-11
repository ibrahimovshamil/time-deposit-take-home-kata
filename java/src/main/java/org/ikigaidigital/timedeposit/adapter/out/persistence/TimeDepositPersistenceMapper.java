package org.ikigaidigital.timedeposit.adapter.out.persistence;

import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.ikigaidigital.timedeposit.domain.model.Withdrawal;

final class TimeDepositPersistenceMapper {

    private TimeDepositPersistenceMapper() {
    }

    static Deposit toDomain(TimeDepositEntity e) {
        return Deposit.builder()
                .id(e.getId())
                .planType(e.getPlanType())
                .balance(e.getBalance())
                .openedDate(e.getOpenedDate())
                .lastInterestAppliedDate(e.getLastInterestAppliedDate())
                .withdrawals(e.getWithdrawals().stream()
                        .map(w -> new Withdrawal(w.getId(), w.getAmount(), w.getDate()))
                        .toList())
                .build();
    }
}
