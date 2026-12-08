package org.ikigaidigital.timedeposit.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record Deposit(Integer id, String planType, BigDecimal balance, LocalDate openedDate,
                      LocalDate lastInterestAppliedDate, List<Withdrawal> withdrawals) {

    public Deposit {
        withdrawals = List.copyOf(withdrawals);
    }
}
