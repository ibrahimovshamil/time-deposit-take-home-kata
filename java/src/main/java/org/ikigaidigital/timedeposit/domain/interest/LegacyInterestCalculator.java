package org.ikigaidigital.timedeposit.domain.interest;

import org.ikigaidigital.TimeDeposit;
import org.ikigaidigital.TimeDepositCalculator;
import org.ikigaidigital.timedeposit.domain.model.Deposit;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class LegacyInterestCalculator implements InterestCalculator {

    private final TimeDepositCalculator calculator;

    public LegacyInterestCalculator(TimeDepositCalculator calculator) {
        this.calculator = calculator;
    }

    @Override
    public List<Deposit> applyMonthlyInterest(List<Deposit> deposits, LocalDate asOf) {
        List<TimeDeposit> legacy = toLegacy(deposits);
        calculator.updateBalance(legacy, asOf);
        return toDeposits(deposits, legacy);
    }

    private static List<TimeDeposit> toLegacy(List<Deposit> deposits) {
        List<TimeDeposit> legacy = new ArrayList<>(deposits.size());
        for (int i = 0; i < deposits.size(); i++) {
            Deposit d = deposits.get(i);
            legacy.add(new TimeDeposit(i,
                    d.planType(),
                    MoneyConversion.toDouble(d.balance()),
                    d.openedDate(),
                    d.lastInterestAppliedDate()));
        }
        return legacy;
    }

    private static List<Deposit> toDeposits(List<Deposit> deposits, List<TimeDeposit> legacy) {
        List<Deposit> result = new ArrayList<>(deposits.size());
        for (int i = 0; i < deposits.size(); i++) {
            Deposit d = deposits.get(i);
            TimeDeposit t = legacy.get(i);
            result.add(new Deposit(d.id(),
                    d.planType(),
                    MoneyConversion.toDecimal(t.getBalance()),
                    d.openedDate(),
                    t.getLastInterestAppliedDate(),
                    d.withdrawals()));
        }
        return List.copyOf(result);
    }
}
