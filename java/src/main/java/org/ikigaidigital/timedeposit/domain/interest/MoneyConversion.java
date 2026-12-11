package org.ikigaidigital.timedeposit.domain.interest;

import java.math.BigDecimal;

final class MoneyConversion {

    private MoneyConversion() {
    }

    static double toDouble(BigDecimal v) {
        return v.doubleValue();
    }

    static BigDecimal toDecimal(double v) {
        return BigDecimal.valueOf(v);
    }
}
