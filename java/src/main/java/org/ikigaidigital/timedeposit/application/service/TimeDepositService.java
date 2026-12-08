package org.ikigaidigital.timedeposit.application.service;

import java.time.LocalDate;
import java.util.List;
import org.ikigaidigital.timedeposit.application.port.in.GetAllTimeDepositsUseCase;
import org.ikigaidigital.timedeposit.application.port.in.UpdateAllBalancesUseCase;
import org.ikigaidigital.timedeposit.application.port.out.TimeDepositRepository;
import org.ikigaidigital.timedeposit.domain.interest.InterestCalculator;
import org.ikigaidigital.timedeposit.domain.model.Deposit;

public class TimeDepositService implements GetAllTimeDepositsUseCase, UpdateAllBalancesUseCase {

    private final TimeDepositRepository repository;
    private final InterestCalculator interestCalculator;

    public TimeDepositService(TimeDepositRepository repository, InterestCalculator interestCalculator) {
        this.repository = repository;
        this.interestCalculator = interestCalculator;
    }

    @Override
    public List<Deposit> getAll() {
        return repository.findAll();
    }

    @Override
    public List<Deposit> updateAll(LocalDate asOf) {
        List<Deposit> updated = interestCalculator.applyMonthlyInterest(repository.findAllForUpdate(), asOf);
        repository.updateBalances(updated);
        return updated;
    }
}
