package org.ikigaidigital.timedeposit.adapter.in.web;

import java.math.RoundingMode;
import java.util.List;
import org.ikigaidigital.timedeposit.adapter.in.web.model.TimeDepositDto;
import org.ikigaidigital.timedeposit.adapter.in.web.model.WithdrawalDto;
import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.ikigaidigital.timedeposit.domain.model.Withdrawal;

final class TimeDepositWebMapper {

    private TimeDepositWebMapper() {
    }

    static List<TimeDepositDto> toDtos(List<Deposit> deposits) {
        return deposits.stream().map(TimeDepositWebMapper::toDto).toList();
    }

    private static TimeDepositDto toDto(Deposit deposit) {
        return new TimeDepositDto()
                .id(deposit.id())
                .planType(deposit.planType())
                .balance(deposit.balance().setScale(2, RoundingMode.HALF_UP))
                .openedDate(deposit.openedDate())
                .lastInterestAppliedDate(deposit.lastInterestAppliedDate())
                .withdrawals(deposit.withdrawals().stream().map(TimeDepositWebMapper::toDto).toList());
    }

    private static WithdrawalDto toDto(Withdrawal withdrawal) {
        return new WithdrawalDto()
                .id(withdrawal.id())
                .amount(withdrawal.amount())
                .date(withdrawal.date());
    }
}
