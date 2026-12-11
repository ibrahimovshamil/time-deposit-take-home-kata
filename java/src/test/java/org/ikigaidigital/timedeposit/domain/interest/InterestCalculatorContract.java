package org.ikigaidigital.timedeposit.domain.interest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.ikigaidigital.timedeposit.testsupport.TestDeposits.aDeposit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.ikigaidigital.timedeposit.domain.model.Withdrawal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public abstract class InterestCalculatorContract {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);

    protected abstract InterestCalculator calculator();

    @ParameterizedTest(name = "{0}")
    @CsvSource(nullValues = "null", textBlock = """
            basic at age 45,                                  basic,   1234567.00, 2024-01-01, null,       2024-02-15, 1235595.81, 2024-02-15
            student at age 45,                                student, 1234567.00, 2024-01-01, null,       2024-02-15, 1237653.42, 2024-02-15
            premium at age 45 earns nothing,                  premium, 1234567.00, 2024-01-01, null,       2024-02-15, 1234567.0,  null
            premium at age 46,                                premium, 1234567.00, 2024-01-01, null,       2024-02-16, 1239711.03, 2024-02-16
            basic at age 30 earns nothing,                    basic,   1000.00,    2024-01-01, null,       2024-01-31, 1000.0,     null
            basic at age 31,                                  basic,   1000.00,    2024-01-01, null,       2024-02-01, 1000.83,    2024-02-01
            student at age 365,                               student, 1000.00,    2024-01-01, null,       2024-12-31, 1002.5,     2024-12-31
            student at age 366 earns nothing,                 student, 1000.00,    2024-01-01, null,       2025-01-01, 1000.0,     null
            plan type is case sensitive,                      Basic,   1000.00,    2024-01-01, null,       2024-04-10, 1000.0,     null
            unknown plan earns nothing,                       gold,    1000.00,    2024-01-01, null,       2024-04-10, 1000.0,     null
            interest rounding to zero still sets date,        student, 1.00,       2024-01-01, null,       2024-02-01, 1.0,        2024-02-01
            half cent rounds down because of binary double,   student, 6.00,       2024-01-01, null,       2024-02-01, 6.01,       2024-02-01
            zero balance earns nothing,                       basic,   0.00,       2024-01-01, null,       2024-02-01, 0.0,        null
            negative balance gets negative interest,          basic,   -1200.00,   2024-01-01, null,       2024-02-01, -1201.0,    null
            opened after as-of earns nothing,                 basic,   1000.00,    2024-03-01, null,       2024-02-01, 1000.0,     null
            existing date kept when no interest,              basic,   1000.00,    2024-01-01, 2023-12-01, 2024-01-11, 1000.0,     2023-12-01
            binary artifact kept exactly,                  basic,   1000.83,    2024-01-01, null,       2024-02-01, 1001.6600000000001, 2024-02-01
            """)
    void singleDepositCases(String description, String planType, BigDecimal balance, LocalDate openedDate,
                            LocalDate priorDate, LocalDate asOfDate, BigDecimal expectedBalance,
                            LocalDate expectedDate) {
        Deposit input = aDeposit().planType(planType).balance(balance).openedDate(openedDate)
                .lastInterestAppliedDate(priorDate).build();

        List<Deposit> result = calculator().applyMonthlyInterest(List.of(input), asOfDate);

        assertThat(result).containsExactly(
                aDeposit().planType(planType).balance(expectedBalance).openedDate(openedDate)
                        .lastInterestAppliedDate(expectedDate).build());
    }

    @Test
    void preservesOrderAndIdsOfMixedList() {
        LocalDate asOf = LocalDate.of(2024, 2, 15);
        List<Deposit> input = List.of(
                aDeposit().id(5).planType("basic").balance(new BigDecimal("1234567.00")).openedDate(OPENED).build(),
                aDeposit().id(4).planType("premium").balance(new BigDecimal("1234567.00")).openedDate(OPENED).build(),
                aDeposit().id(3).planType("student").balance(new BigDecimal("1000.00")).openedDate(OPENED).build(),
                aDeposit().id(2).planType("gold").balance(new BigDecimal("1000.00")).openedDate(OPENED).build(),
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.00")).openedDate(OPENED)
                        .lastInterestAppliedDate(LocalDate.of(2023, 12, 1)).build());

        List<Deposit> result = calculator().applyMonthlyInterest(input, asOf);

        assertThat(result).containsExactly(
                aDeposit().id(5).planType("basic").balance(new BigDecimal("1235595.81")).openedDate(OPENED)
                        .lastInterestAppliedDate(asOf).build(),
                aDeposit().id(4).planType("premium").balance(new BigDecimal("1234567.0")).openedDate(OPENED).build(),
                aDeposit().id(3).planType("student").balance(new BigDecimal("1002.5")).openedDate(OPENED)
                        .lastInterestAppliedDate(asOf).build(),
                aDeposit().id(2).planType("gold").balance(new BigDecimal("1000.0")).openedDate(OPENED).build(),
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.83")).openedDate(OPENED)
                        .lastInterestAppliedDate(asOf).build());
    }

    @Test
    void carriesWithdrawalsThroughAndIgnoresThem() {
        List<Withdrawal> withdrawals = List.of(
                new Withdrawal(1, new BigDecimal("100.00"), LocalDate.of(2024, 1, 15)),
                new Withdrawal(2, new BigDecimal("50.00"), LocalDate.of(2024, 1, 20)));
        Deposit input = aDeposit().planType("basic").balance(new BigDecimal("1000.00")).openedDate(OPENED)
                .withdrawals(withdrawals).build();
        LocalDate asOf = LocalDate.of(2024, 2, 1);

        List<Deposit> result = calculator().applyMonthlyInterest(List.of(input), asOf);

        assertThat(result).containsExactly(
                aDeposit().planType("basic").balance(new BigDecimal("1000.83")).openedDate(OPENED)
                        .lastInterestAppliedDate(asOf).withdrawals(withdrawals).build());
    }

    @Test
    void doesNotModifyInputList() {
        Deposit d = aDeposit().planType("basic").balance(new BigDecimal("1000.00")).openedDate(OPENED).build();
        List<Deposit> input = new ArrayList<>(List.of(d));

        List<Deposit> result = calculator().applyMonthlyInterest(input, LocalDate.of(2024, 2, 1));

        assertThat(result).isNotSameAs(input);
        assertThat(input).containsExactly(d);
        assertThat(d.balance()).isEqualTo(new BigDecimal("1000.00"));
        assertThat(d.lastInterestAppliedDate()).isNull();
        assertThat(result).hasSize(1);
        assertThat(result.get(0).balance()).isEqualTo(new BigDecimal("1000.83"));
    }

    @Test
    void emptyListGivesEmptyList() {
        assertThat(calculator().applyMonthlyInterest(List.of(), LocalDate.of(2024, 2, 1))).isEmpty();
    }

    @Test
    void runningTwiceOnTheResultPaysTwice() {
        LocalDate asOf = LocalDate.of(2024, 2, 1);
        List<Deposit> once = calculator().applyMonthlyInterest(
                List.of(aDeposit().planType("basic").balance(new BigDecimal("1000.00")).openedDate(OPENED).build()),
                asOf);

        List<Deposit> twice = calculator().applyMonthlyInterest(once, asOf);

        assertThat(twice).containsExactly(
                aDeposit().planType("basic").balance(new BigDecimal("1001.6600000000001")).openedDate(OPENED)
                        .lastInterestAppliedDate(asOf).build());
    }

    @Test
    void chainedRunsCarryTheExactBalance() {
        LocalDate asOf = LocalDate.of(2024, 2, 1);
        List<Deposit> current = List.of(
                aDeposit().planType("basic").balance(new BigDecimal("17.93")).openedDate(OPENED).build());
        List<BigDecimal> balances = new ArrayList<>();

        for (int run = 0; run < 8; run++) {
            current = calculator().applyMonthlyInterest(current, asOf);
            balances.add(current.get(0).balance());
        }

        assertThat(balances).containsExactly(new BigDecimal("17.94"), new BigDecimal("17.950000000000003"),
                new BigDecimal("17.960000000000004"), new BigDecimal("17.970000000000006"),
                new BigDecimal("17.980000000000008"), new BigDecimal("17.99000000000001"),
                new BigDecimal("18.00000000000001"), new BigDecimal("18.02000000000001"));
        assertThat(current.get(0)).isEqualTo(
                aDeposit().planType("basic").balance(new BigDecimal("18.02000000000001")).openedDate(OPENED)
                        .lastInterestAppliedDate(asOf).build());
    }
}
