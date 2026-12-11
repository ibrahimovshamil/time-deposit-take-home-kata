package org.ikigaidigital.timedeposit.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.ikigaidigital.timedeposit.testsupport.TestDeposits.aDeposit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.ikigaidigital.TimeDepositCalculator;
import org.ikigaidigital.timedeposit.application.port.out.TimeDepositRepository;
import org.ikigaidigital.timedeposit.domain.interest.LegacyInterestCalculator;
import org.ikigaidigital.timedeposit.domain.model.Deposit;
import org.ikigaidigital.timedeposit.domain.model.Withdrawal;
import org.junit.jupiter.api.Test;

class TimeDepositServiceTest {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);

    private static TimeDepositService serviceOver(InMemoryTimeDepositRepository repo) {
        return new TimeDepositService(repo, new LegacyInterestCalculator(new TimeDepositCalculator()));
    }

    @Test
    void getAllReadsWithoutLockingOrWriting() {
        Deposit d1 = aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.00")).openedDate(OPENED)
                .withdrawals(List.of(new Withdrawal(1, new BigDecimal("100.00"), LocalDate.of(2024, 1, 15))))
                .build();
        Deposit d2 = aDeposit().id(2).planType("gold").balance(new BigDecimal("1000.00")).openedDate(OPENED).build();
        InMemoryTimeDepositRepository repo = new InMemoryTimeDepositRepository(d1, d2);

        assertThat(serviceOver(repo).getAll()).containsExactly(d1, d2);
        assertThat(repo.findAllCalls).isEqualTo(1);
        assertThat(repo.findAllForUpdateCalls).isEqualTo(0);
        assertThat(repo.updateBalancesCalls).isEmpty();
    }

    @Test
    void updateAllReadsWithLockAppliesOneMonthToEveryDepositStoresAndReturnsThem() {
        InMemoryTimeDepositRepository repo = new InMemoryTimeDepositRepository(
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.00")).openedDate(OPENED).build(),
                aDeposit().id(2).planType("gold").balance(new BigDecimal("1000.00")).openedDate(OPENED).build(),
                aDeposit().id(3).planType("basic").balance(new BigDecimal("1234567.00")).openedDate(OPENED).build());
        LocalDate asOf = LocalDate.of(2024, 2, 15);

        List<Deposit> expected = List.of(
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.83")).openedDate(OPENED)
                        .lastInterestAppliedDate(asOf).build(),
                aDeposit().id(2).planType("gold").balance(new BigDecimal("1000.0")).openedDate(OPENED).build(),
                aDeposit().id(3).planType("basic").balance(new BigDecimal("1235595.81")).openedDate(OPENED)
                        .lastInterestAppliedDate(asOf).build());

        assertThat(serviceOver(repo).updateAll(asOf)).containsExactlyElementsOf(expected);
        assertThat(repo.findAllForUpdateCalls).isEqualTo(1);
        assertThat(repo.findAllCalls).isEqualTo(0);
        assertThat(repo.updateBalancesCalls).containsExactly(expected);
    }

    @Test
    void updateAllTwiceCompounds() {
        InMemoryTimeDepositRepository repo = new InMemoryTimeDepositRepository(
                aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.00")).openedDate(OPENED).build());
        TimeDepositService service = serviceOver(repo);
        LocalDate asOf = LocalDate.of(2024, 2, 1);

        List<Deposit> first = service.updateAll(asOf);
        List<Deposit> second = service.updateAll(asOf);

        assertThat(first).containsExactly(aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.83"))
                .openedDate(OPENED).lastInterestAppliedDate(asOf).build());
        assertThat(second).containsExactly(aDeposit().id(1).planType("basic")
                .balance(new BigDecimal("1001.6600000000001")).openedDate(OPENED).lastInterestAppliedDate(asOf).build());
    }

    private static final class InMemoryTimeDepositRepository implements TimeDepositRepository {
        private final List<Deposit> stored = new ArrayList<>();
        int findAllCalls;
        int findAllForUpdateCalls;
        final List<List<Deposit>> updateBalancesCalls = new ArrayList<>();

        InMemoryTimeDepositRepository(Deposit... seed) {
            stored.addAll(List.of(seed));
        }

        @Override
        public List<Deposit> findAll() {
            findAllCalls++;
            return List.copyOf(stored);
        }

        @Override
        public List<Deposit> findAllForUpdate() {
            findAllForUpdateCalls++;
            return List.copyOf(stored);
        }

        @Override
        public void updateBalances(List<Deposit> deposits) {
            updateBalancesCalls.add(List.copyOf(deposits));
            for (Deposit written : deposits) {
                for (int i = 0; i < stored.size(); i++) {
                    Deposit old = stored.get(i);
                    if (old.id().equals(written.id())) {
                        stored.set(i, old.withInterestApplied(written.balance(), written.lastInterestAppliedDate()));
                    }
                }
            }
        }
    }
}
