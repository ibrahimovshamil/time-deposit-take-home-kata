package org.ikigaidigital.timedeposit.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "timeDeposits")
class TimeDepositEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "planType", nullable = false, updatable = false)
    private String planType;

    @Column(name = "openedDate", nullable = false, updatable = false)
    private LocalDate openedDate;

    @Column(name = "lastInterestAppliedDate")
    private LocalDate lastInterestAppliedDate;

    @Column(name = "balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @OneToMany(mappedBy = "timeDeposit")
    @OrderBy("date ASC, id ASC")
    private List<WithdrawalEntity> withdrawals = new ArrayList<>();

    protected TimeDepositEntity() {
    }

    Integer getId() {
        return id;
    }

    String getPlanType() {
        return planType;
    }

    LocalDate getOpenedDate() {
        return openedDate;
    }

    LocalDate getLastInterestAppliedDate() {
        return lastInterestAppliedDate;
    }

    BigDecimal getBalance() {
        return balance;
    }

    List<WithdrawalEntity> getWithdrawals() {
        return withdrawals;
    }

    void applyBalanceUpdate(BigDecimal balance, LocalDate lastInterestAppliedDate) {
        this.balance = balance;
        this.lastInterestAppliedDate = lastInterestAppliedDate;
    }
}
