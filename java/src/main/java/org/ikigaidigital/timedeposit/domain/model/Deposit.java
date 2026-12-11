package org.ikigaidigital.timedeposit.domain.model;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Builder
public record Deposit(Integer id, String planType, BigDecimal balance, LocalDate openedDate,
                      LocalDate lastInterestAppliedDate, List<Withdrawal> withdrawals) {

    public Deposit {
        withdrawals = withdrawals == null ? List.of() : List.copyOf(withdrawals);
    }

    /** A copy with only the balance and the last-interest date replaced. */
    public Deposit withInterestApplied(BigDecimal balance, LocalDate lastInterestAppliedDate) {
        return new Deposit(id, planType, balance, openedDate, lastInterestAppliedDate, withdrawals);
    }
}
