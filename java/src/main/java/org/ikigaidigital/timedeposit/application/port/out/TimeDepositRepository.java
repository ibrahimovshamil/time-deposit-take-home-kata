package org.ikigaidigital.timedeposit.application.port.out;

import java.util.List;
import org.ikigaidigital.timedeposit.domain.model.Deposit;

public interface TimeDepositRepository {

    /**
     * Returns all deposits with their withdrawals, ordered by id ascending.
     */
    List<Deposit> findAll();

    /**
     * Same content and order as {@link #findAll()}, with the rows locked for the
     * surrounding transaction.
     */
    List<Deposit> findAllForUpdate();

    /**
     * Updates each deposit by id, writing only {@code balance} and
     * {@code lastInterestAppliedDate}. Every other field, including withdrawals, is ignored.
     */
    void updateBalances(List<Deposit> deposits);
}
