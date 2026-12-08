package org.ikigaidigital.timedeposit.domain.interest;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class MoneyConversion {

    private MoneyConversion() {
    }

    static double toDouble(BigDecimal v) {
        return v.doubleValue();
    }

    static BigDecimal toMoney(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP);
    }
}
