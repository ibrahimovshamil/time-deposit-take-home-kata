package org.ikigaidigital.timedeposit.domain.interest;

import org.ikigaidigital.timedeposit.domain.model.Deposit;

import java.time.LocalDate;
import java.util.List;

/**
 * Port for applying one month of interest to deposits.
 *
 * <p>Contract: returns a new list of the same size and order; the input list and its deposits
 * are left untouched; every returned balance has scale 2; {@code id}, {@code planType},
 * {@code openedDate} and {@code withdrawals} are carried through unchanged.
 */
public interface InterestCalculator {

    List<Deposit> applyMonthlyInterest(List<Deposit> deposits, LocalDate asOf);
}
