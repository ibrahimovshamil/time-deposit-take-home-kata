# Assumptions

Details the brief leaves open, what was assumed, and why. The code is the source of truth:
where the brief and `TimeDepositCalculator` disagree, the code wins.

## Time and dates

## API

- **Order of deposits.**
  *Unclear:* the brief says "get all time deposits" but gives no order and no paging.
  *Assumed:* both endpoints return every deposit, ordered by id ascending, with no pagination.
  *Why:* a stable order makes responses predictable and testable; paging was not asked for.

## Persistence

## Money and precision

- **Converting between decimal balances and the calculator's `double`.**
  *Unclear:* the brief stores balances as Decimal, but the existing calculator works in `double`, and the brief does not say how to convert.
  *Assumed:* a balance enters the calculator as `BigDecimal.doubleValue()`. The result comes back as `BigDecimal.valueOf(double).setScale(2, HALF_UP)`, so every balance the service returns has exactly 2 decimal places.
  *Why:* the calculator's arithmetic is untouched (same double in, same double out), so results are preserved. Only the last conversion removes binary-fraction noise: for example the calculator's `1001.6600000000001` is kept as `1001.66`. Balances with up to 15 significant digits (below 10^13 with cents) convert exactly in both directions.

- **Single currency.**
  *Unclear:* the brief says a single currency is assumed, but not which one or how many decimal places it has.
  *Assumed:* there is no currency field anywhere. Balances, interest and withdrawals are all in the bank's one currency with 2 minor units (cents), and there is no FX conversion.
  *Why:* the calculator rounds interest to 2 decimal places, which matches a 2-decimal currency. Adding a currency field would be unused data.

## Calculation behaviour

- **Withdrawals do not change the balance or the interest.**
  *Unclear:* the brief stores and returns withdrawals, but does not say whether they reduce the balance or the interest.
  *Assumed:* they do not. They are stored and returned unchanged, and the calculation ignores them.
  *Why:* the existing calculator never looks at withdrawals, and its results must be preserved. Each deposit in the domain model already carries its withdrawals, so a future interest rule can use them without changing the model.

## Scope

- **Updating all balances at once.**
  *Unclear:* the brief does not say how many deposits exist or whether updates must be batched.
  *Assumed:* one update call loads all deposits, applies one month of interest in memory and writes every balance back (unchanged ones included), then returns them.
  *Why:* simplest correct behaviour for the expected size. Chunked processing is a later change behind the same use case.
