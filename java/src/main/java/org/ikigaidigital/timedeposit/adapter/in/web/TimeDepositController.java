package org.ikigaidigital.timedeposit.adapter.in.web;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.ikigaidigital.timedeposit.adapter.in.web.api.TimeDepositsApi;
import org.ikigaidigital.timedeposit.adapter.in.web.model.TimeDepositDto;
import org.ikigaidigital.timedeposit.application.port.in.GetAllTimeDepositsUseCase;
import org.ikigaidigital.timedeposit.application.port.in.UpdateAllBalancesUseCase;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TimeDepositController implements TimeDepositsApi {

    private final GetAllTimeDepositsUseCase getAll;
    private final UpdateAllBalancesUseCase updateAll;
    private final Clock clock;

    TimeDepositController(GetAllTimeDepositsUseCase getAll, UpdateAllBalancesUseCase updateAll, Clock clock) {
        this.getAll = getAll;
        this.updateAll = updateAll;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<List<TimeDepositDto>> getAllTimeDeposits() {
        return ResponseEntity.ok(TimeDepositWebMapper.toDtos(getAll.getAll()));
    }

    @Override
    public ResponseEntity<List<TimeDepositDto>> updateAllBalances(LocalDate asOfDate) {
        LocalDate asOf = asOfDate != null ? asOfDate : LocalDate.now(clock);
        return ResponseEntity.ok(TimeDepositWebMapper.toDtos(updateAll.updateAll(asOf)));
    }
}
