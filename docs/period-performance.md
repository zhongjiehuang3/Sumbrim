# Period performance

[English](period-performance.md) · [简体中文](period-performance.zh-CN.md)

Sign in and open **Financial Report** to see the purchasing-power estimate. The report reads your existing accounts and transactions together with the inflation observations already stored in Sumbrim. It calculates the estimate when the page loads or refreshes.

## Calculation basis

The report covers 12 completed months. If inflation observations for the currencies held in the latest completed month end at different times, the period ends at the earliest available cutoff among those currencies. Each account contributes from its recorded opening date through its recorded closing date or the end of the period.

- For cash accounts, reverse recorded inflows and outflows from the recorded balance. A balance edit without a corresponding transaction can affect estimates for earlier dates.
- For investments, subtract cumulative withdrawals from contributions and use zero if the result is negative.
- Transfers affect each account from the day after posting.

### Inflation allowance

For each currency and month, sum the daily balances in minor units. Multiply that sum by the month's year-on-year inflation percentage, divide by 100 and divide by the number of days in that calendar year (365 or 366). A missing rate for a nonzero monthly balance sum makes the estimate unavailable.

Sum the allowances for each native currency before rounding to the nearest minor unit. Convert each rounded subtotal at the report's reference rate, round to the nearest reporting-currency minor unit and add the results. Both steps round ties away from zero.

## Saved period reports

Previously saved reports remain available for viewing, export and deletion. Their calculation uses dated reference rates for foreign-currency values. The ordinary cash-flow overview uses report-time reference rates and labels that basis separately.

- **Nominal profit** equals closing value minus opening value minus net external inflows.
- **Preservation target** restates the opening value and each month's signed external flows in closing-month purchasing power. Multiply each amount by the closing month's CPI and divide by the CPI for that amount's month. CPI values must be positive. Missing required indices give `MISSING_CPI`.
- **Money-weighted return** is the dated internal rate of return for the period. The result is unavailable if the nonzero cash flows never change sign or change sign more than once.
- **Time-weighted return** compounds returns between valuations, with external flows recorded at the end of the day. The closing value includes closing-day flows. A zero or negative starting value for a subperiod gives `INVALID_CAPITAL`.

Amounts use two decimal places. Both returns are nominal, non-annualized percentages with four decimal places. The report rounds half away from zero (`HALF_UP`).

## Deployment

The ledger estimate uses existing asset, transaction, journal and inflation tables. For an installation upgrading from before saved period reports, provision `SAVED_PERIOD_REPORTS` in both finance schemas through the standard [migration procedure](../README.md#maintenance-and-migration). The live archive reads the primary table and removes saved reports during user deletion.

## References

- [ONS UK CPI index D7BT](https://www.ons.gov.uk/economy/inflationandpriceindices/timeseries/d7bt/mm23)
- [BLS purchasing power methodology](https://www.bls.gov/cpi/factsheets/purchasing-power-constant-dollars.htm)
- [CFA Institute GIPS handbook](https://www.gipsstandards.org/standards/gips-standards-for-firms/gips-standards-handbook-for-firms/)
