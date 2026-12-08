package org.ikigaidigital.timedeposit.application.port.in;

import java.util.List;
import org.ikigaidigital.timedeposit.domain.model.Deposit;

public interface GetAllTimeDepositsUseCase {

    /**
     * Returns every deposit with its withdrawals, ordered by id ascending.
     */
    List<Deposit> getAll();
}
