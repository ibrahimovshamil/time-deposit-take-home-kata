package org.ikigaidigital;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TimeDepositCalculatorTest {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);

    private static TimeDeposit deposit(String plan, double balance, LocalDate opened) {
        return new TimeDeposit(1, plan, balance, opened);
    }

    private static void applyOnce(TimeDeposit deposit, LocalDate asOf) {
        List<TimeDeposit> list = new ArrayList<>();
        list.add(deposit);
        new TimeDepositCalculator().updateBalance(list, asOf);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(nullValues = "null", textBlock = """
            basic at age 45 earns one twelfth of one percent,        basic,   1234567.00, 2024-01-01, null,       2024-02-15, 1235595.81, 2024-02-15
            student at age 45 earns one twelfth of three percent,    student, 1234567.00, 2024-01-01, null,       2024-02-15, 1237653.42, 2024-02-15
            premium at age 45 earns nothing,                         premium, 1234567.00, 2024-01-01, null,       2024-02-15, 1234567.0,  null
            premium at age 46 earns one twelfth of five percent,     premium, 1234567.00, 2024-01-01, null,       2024-02-16, 1239711.03, 2024-02-16
            basic at age 30 earns nothing,                           basic,   1000.00,    2024-01-01, null,       2024-01-31, 1000.0,     null
            basic at age 31 earns interest,                          basic,   1000.00,    2024-01-01, null,       2024-02-01, 1000.83,    2024-02-01
            student at age 365 earns interest,                       student, 1000.00,    2024-01-01, null,       2024-12-31, 1002.5,     2024-12-31
            student at age 366 earns nothing,                        student, 1000.00,    2024-01-01, null,       2025-01-01, 1000.0,     null
            plan type is case sensitive,                             Basic,   1000.00,    2024-01-01, null,       2024-04-10, 1000.0,     null
            unknown plan type earns nothing,                         gold,    1000.00,    2024-01-01, null,       2024-04-10, 1000.0,     null
            interest rounding to zero still sets date,               student, 1.00,       2024-01-01, null,       2024-02-01, 1.0,        2024-02-01
            half cent interest rounds down because of binary double, student, 6.00,       2024-01-01, null,       2024-02-01, 6.01,       2024-02-01
            zero balance earns nothing and date not set,             basic,   0.0,        2024-01-01, null,       2024-02-01, 0.0,        null
            negative balance gets negative interest and date not set, basic,  -1200.00,   2024-01-01, null,       2024-02-01, -1201.0,    null
            opened after as-of date earns nothing,                   basic,   1000.00,    2024-03-01, null,       2024-02-01, 1000.0,     null
            existing date kept when no interest paid,                basic,   1000.00,    2024-01-01, 2023-12-01, 2024-01-11, 1000.0,     2023-12-01
            null plan type at age 30 does not throw,                 null,    1000.00,    2024-01-01, null,       2024-01-31, 1000.0,     null
            """)
    void singleDeposit(
            String description,
            String planType,
            double balance,
            LocalDate openedDate,
            LocalDate priorDate,
            LocalDate asOfDate,
            double expectedBalance,
            LocalDate expectedDate) {
        TimeDeposit d = new TimeDeposit(1, planType, balance, openedDate, priorDate);

        applyOnce(d, asOfDate);

        assertThat(d.getBalance()).isEqualTo(expectedBalance);
        assertThat(d.getLastInterestAppliedDate()).isEqualTo(expectedDate);
    }

    @Test
    void runningTwicePaysTwice() {
        TimeDeposit d = deposit("basic", 1000.00, OPENED);
        List<TimeDeposit> list = new ArrayList<>();
        list.add(d);
        TimeDepositCalculator calculator = new TimeDepositCalculator();
        calculator.updateBalance(list, LocalDate.of(2024, 2, 1));
        calculator.updateBalance(list, LocalDate.of(2024, 2, 1));
        assertThat(d.getBalance()).isEqualTo(1001.6600000000001);
        assertThat(d.getLastInterestAppliedDate()).isEqualTo(LocalDate.of(2024, 2, 1));
    }

    @Test
    void chainedRunsCarryTheUnroundedDoubleBalance() {
        TimeDeposit d = deposit("basic", 17.93, OPENED);
        List<TimeDeposit> list = new ArrayList<>();
        list.add(d);
        TimeDepositCalculator calculator = new TimeDepositCalculator();
        List<Double> balances = new ArrayList<>();

        for (int run = 0; run < 8; run++) {
            calculator.updateBalance(list, LocalDate.of(2024, 2, 1));
            balances.add(d.getBalance());
        }

        assertThat(balances).containsExactly(17.94, 17.950000000000003, 17.960000000000004,
                17.970000000000006, 17.980000000000008, 17.99000000000001, 18.00000000000001,
                18.02000000000001);
        assertThat(d.getLastInterestAppliedDate()).isEqualTo(LocalDate.of(2024, 2, 1));
    }

    @Test
    void mixedListEachDepositIndependent() {
        List<TimeDeposit> list = new ArrayList<>();
        list.add(new TimeDeposit(1, "basic", 1234567.00, OPENED));
        list.add(new TimeDeposit(2, "premium", 1234567.00, OPENED));
        list.add(new TimeDeposit(3, "student", 1000.00, OPENED));
        list.add(new TimeDeposit(4, "gold", 1000.00, OPENED));
        list.add(new TimeDeposit(5, "basic", 1000.00, OPENED, LocalDate.of(2023, 12, 1)));

        new TimeDepositCalculator().updateBalance(list, LocalDate.of(2024, 2, 15));

        assertThat(list.get(0).getId()).isEqualTo(1);
        assertThat(list.get(0).getBalance()).isEqualTo(1235595.81);
        assertThat(list.get(0).getLastInterestAppliedDate()).isEqualTo(LocalDate.of(2024, 2, 15));

        assertThat(list.get(1).getId()).isEqualTo(2);
        assertThat(list.get(1).getBalance()).isEqualTo(1234567.0);
        assertThat(list.get(1).getLastInterestAppliedDate()).isNull();

        assertThat(list.get(2).getId()).isEqualTo(3);
        assertThat(list.get(2).getBalance()).isEqualTo(1002.5);
        assertThat(list.get(2).getLastInterestAppliedDate()).isEqualTo(LocalDate.of(2024, 2, 15));

        assertThat(list.get(3).getId()).isEqualTo(4);
        assertThat(list.get(3).getBalance()).isEqualTo(1000.0);
        assertThat(list.get(3).getLastInterestAppliedDate()).isNull();

        assertThat(list.get(4).getId()).isEqualTo(5);
        assertThat(list.get(4).getBalance()).isEqualTo(1000.83);
        assertThat(list.get(4).getLastInterestAppliedDate()).isEqualTo(LocalDate.of(2024, 2, 15));
    }

    @Test
    void nullPlanTypeAtAge31Throws() {
        TimeDeposit d = deposit(null, 1000.00, OPENED);
        assertThatThrownBy(() -> applyOnce(d, LocalDate.of(2024, 2, 1)))
                .isInstanceOf(NullPointerException.class);
    }
}
