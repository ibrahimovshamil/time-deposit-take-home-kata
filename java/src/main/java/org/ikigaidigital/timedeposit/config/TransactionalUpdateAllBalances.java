package org.ikigaidigital.timedeposit.config;

import java.time.LocalDate;
import java.util.List;
import org.ikigaidigital.timedeposit.application.port.in.UpdateAllBalancesUseCase;
import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.springframework.transaction.support.TransactionOperations;

public final class TransactionalUpdateAllBalances implements UpdateAllBalancesUseCase {

    private final UpdateAllBalancesUseCase delegate;
    private final TransactionOperations tx;

    public TransactionalUpdateAllBalances(UpdateAllBalancesUseCase delegate, TransactionOperations tx) {
        this.delegate = delegate;
        this.tx = tx;
    }

    @Override
    public List<Deposit> updateAll(LocalDate asOf) {
        return tx.execute(status -> delegate.updateAll(asOf));
    }
}
