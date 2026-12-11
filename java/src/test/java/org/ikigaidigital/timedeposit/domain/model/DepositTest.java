package org.ikigaidigital.timedeposit.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DepositTest {

    @Test
    void withdrawalsAreCopiedOnConstruction() {
        Withdrawal first = new Withdrawal(1, new BigDecimal("100.00"), LocalDate.of(2024, 1, 15));
        List<Withdrawal> source = new ArrayList<>(List.of(first));
        Deposit deposit = Deposit.builder()
                .id(1)
                .planType("basic")
                .balance(new BigDecimal("1000.00"))
                .openedDate(LocalDate.of(2024, 1, 1))
                .withdrawals(source)
                .build();

        source.add(new Withdrawal(2, new BigDecimal("50.00"), LocalDate.of(2024, 1, 20)));

        assertThat(deposit.withdrawals()).containsExactly(first);
        assertThatThrownBy(() -> deposit.withdrawals().add(first))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void withInterestAppliedChangesOnlyBalanceAndLastInterestAppliedDate() {
        Withdrawal w = new Withdrawal(1, new BigDecimal("100.00"), LocalDate.of(2024, 1, 15));
        Deposit original = new Deposit(7, "premium", new BigDecimal("1234567.00"),
                LocalDate.of(2023, 6, 15), LocalDate.of(2024, 1, 15), List.of(w));

        Deposit result = original.withInterestApplied(new BigDecimal("1239711.03"), LocalDate.of(2024, 2, 15));

        assertThat(result).isEqualTo(new Deposit(7, "premium", new BigDecimal("1239711.03"),
                LocalDate.of(2023, 6, 15), LocalDate.of(2024, 2, 15), List.of(w)));
        assertThat(original.balance()).isEqualTo(new BigDecimal("1234567.00"));
        assertThat(original.lastInterestAppliedDate()).isEqualTo(LocalDate.of(2024, 1, 15));
    }

    @Test
    void builderSetsEveryField() {
        Withdrawal w = new Withdrawal(1, new BigDecimal("100.00"), LocalDate.of(2024, 1, 15));

        Deposit built = Deposit.builder()
                .id(7)
                .planType("premium")
                .balance(new BigDecimal("1234567.00"))
                .openedDate(LocalDate.of(2023, 6, 15))
                .lastInterestAppliedDate(LocalDate.of(2024, 1, 15))
                .withdrawals(List.of(w))
                .build();

        assertThat(built).isEqualTo(new Deposit(7, "premium", new BigDecimal("1234567.00"),
                LocalDate.of(2023, 6, 15), LocalDate.of(2024, 1, 15), List.of(w)));
    }

    @Test
    void builderDefaultsToNullFieldsAndNoWithdrawals() {
        assertThat(Deposit.builder().build()).isEqualTo(new Deposit(null, null, null, null, null, List.of()));
    }
}
