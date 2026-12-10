package org.ikigaidigital.timedeposit.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface TimeDepositJpaRepository extends JpaRepository<TimeDepositEntity, Integer> {

    @Query("select d from TimeDepositEntity d left join fetch d.withdrawals w order by d.id, w.date, w.id")
    List<TimeDepositEntity> findAllWithWithdrawals();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from TimeDepositEntity d order by d.id")
    List<TimeDepositEntity> lockAllOrderById();
}
