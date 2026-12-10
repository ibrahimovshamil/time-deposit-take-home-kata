package org.ikigaidigital.timedeposit.adapter.out.persistence;

import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.ikigaidigital.timedeposit.domain.model.Withdrawal;

final class TimeDepositPersistenceMapper {

    private TimeDepositPersistenceMapper() {
    }

    static Deposit toDomain(TimeDepositEntity e) {
        return new Deposit(e.getId(), e.getPlanType(), e.getBalance(), e.getOpenedDate(),
                e.getLastInterestAppliedDate(),
                e.getWithdrawals().stream()
                        .map(w -> new Withdrawal(w.getId(), w.getAmount(), w.getDate()))
                        .toList());
    }
}
