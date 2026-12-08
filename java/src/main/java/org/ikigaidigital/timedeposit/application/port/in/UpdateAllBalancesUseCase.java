package org.ikigaidigital.timedeposit.application.port.in;

import java.time.LocalDate;
import java.util.List;
import org.ikigaidigital.timedeposit.domain.model.Deposit;

public interface UpdateAllBalancesUseCase {

    /**
     * Applies one month of interest to every deposit, stores the result and returns the
     * updated deposits in id order. {@code asOf} is required. Each call pays interest
     * again; there is no guard against repeated runs.
     */
    List<Deposit> updateAll(LocalDate asOf);
}
