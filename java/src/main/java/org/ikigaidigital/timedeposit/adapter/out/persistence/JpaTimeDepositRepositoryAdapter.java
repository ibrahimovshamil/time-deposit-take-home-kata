package org.ikigaidigital.timedeposit.adapter.out.persistence;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import java.util.List;
import java.util.Map;
import org.ikigaidigital.timedeposit.application.port.out.TimeDepositRepository;
import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JpaTimeDepositRepositoryAdapter implements TimeDepositRepository {

    private final TimeDepositJpaRepository jpa;

    JpaTimeDepositRepositoryAdapter(TimeDepositJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Deposit> findAll() {
        return map(jpa.findAllWithWithdrawals());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Deposit> findAllForUpdate() {
        jpa.lockAllOrderById();
        return map(jpa.findAllWithWithdrawals());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateBalances(List<Deposit> deposits) {
        Map<Integer, Deposit> byId = deposits.stream().collect(toMap(Deposit::id, identity()));
        jpa.findAllById(byId.keySet()).forEach(e -> {
            Deposit d = byId.get(e.getId());
            e.applyBalanceUpdate(d.balance(), d.lastInterestAppliedDate());
        });
    }

    private static List<Deposit> map(List<TimeDepositEntity> entities) {
        return entities.stream().map(TimeDepositPersistenceMapper::toDomain).toList();
    }
}
