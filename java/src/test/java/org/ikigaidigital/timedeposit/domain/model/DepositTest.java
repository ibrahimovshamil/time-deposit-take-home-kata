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
        Deposit deposit = new Deposit(1, "basic", new BigDecimal("1000.00"),
                LocalDate.of(2024, 1, 1), null, source);

        source.add(new Withdrawal(2, new BigDecimal("50.00"), LocalDate.of(2024, 1, 20)));

        assertThat(deposit.withdrawals()).containsExactly(first);
        assertThatThrownBy(() -> deposit.withdrawals().add(first))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
