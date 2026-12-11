package org.ikigaidigital.timedeposit.domain.interest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.ikigaidigital.timedeposit.testsupport.TestDeposits.aDeposit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.ikigaidigital.TimeDepositCalculator;
import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.junit.jupiter.api.Test;

class LegacyInterestCalculatorTest extends InterestCalculatorContract {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);

    @Override
    protected InterestCalculator calculator() {
        return new LegacyInterestCalculator(new TimeDepositCalculator());
    }

    @Test
    void nullPlanTypeAtAge30IsUnchangedLikeTheOriginal() {
        Deposit input = aDeposit().planType(null).balance(new BigDecimal("1000.00")).openedDate(OPENED).build();

        List<Deposit> result = calculator().applyMonthlyInterest(List.of(input), LocalDate.of(2024, 1, 31));

        assertThat(result).containsExactly(
                aDeposit().planType(null).balance(new BigDecimal("1000.0")).openedDate(OPENED).build());
    }

    @Test
    void nullPlanTypeAtAge31ThrowsLikeTheOriginal() {
        Deposit input = aDeposit().planType(null).balance(new BigDecimal("1000.00")).openedDate(OPENED).build();

        assertThatThrownBy(() -> calculator().applyMonthlyInterest(List.of(input), LocalDate.of(2024, 2, 1)))
                .isInstanceOf(NullPointerException.class);
    }
}
