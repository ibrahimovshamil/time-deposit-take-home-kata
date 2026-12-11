package org.ikigaidigital.timedeposit.testsupport;

import org.ikigaidigital.timedeposit.domain.model.Deposit;

/**
 * Test data builder. Defaults only for fields that never drive the interest result:
 * id 1, no last-interest date, no withdrawals. planType, balance and openedDate have no
 * default, so every test states them.
 */
public final class TestDeposits {

    private TestDeposits() {
    }

    public static Deposit.DepositBuilder aDeposit() {
        return Deposit.builder().id(1);
    }
}
