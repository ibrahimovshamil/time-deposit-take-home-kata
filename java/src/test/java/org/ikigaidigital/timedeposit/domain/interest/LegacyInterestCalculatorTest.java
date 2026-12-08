package org.ikigaidigital.timedeposit.domain.interest;

import org.ikigaidigital.TimeDepositCalculator;

class LegacyInterestCalculatorTest extends InterestCalculatorContract {

    @Override
    protected InterestCalculator calculator() {
        return new LegacyInterestCalculator(new TimeDepositCalculator());
    }
}
