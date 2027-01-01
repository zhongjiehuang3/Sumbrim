import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import Model.ExternalAPI.ExchangeFixtures;
import Model.ExternalAPI.ExchangeRate;
import Model.Tools.Computing;
import Model.Tools.ExchangeRateForVariousCurrencies;
import java.lang.reflect.Field;
import java.util.Map;
import org.junit.Test;

/** All exchange-rate tests use in-memory snapshots and never invoke an external provider. */
public class MoneyExchangeRateTest {
    @Test
    public void allTenCurrenciesUseTheSameDailyCrossRates() throws Exception {
        Map<String, Double> values =
                Map.of(
                        "USD", 1.0,
                        "GBP", 0.8,
                        "CNY", 7.2,
                        "EUR", 0.9,
                        "JPY", 150.0,
                        "HKD", 7.8,
                        "AUD", 1.5,
                        "CAD", 1.4,
                        "CHF", 0.88,
                        "SGD", 1.3);
        withRate(
                new ExchangeRate.DailySnapshot(
                        values,
                        "2026-10-16T00:00:00Z",
                        "ecb",
                        "2026-10-16",
                        "2026-10-16T15:00:00Z"),
                () -> {
                    for (String from : values.keySet()) {
                        for (String to : values.keySet()) {
                            long expected =
                                    Math.round(10_000.0 * values.get(to) / values.get(from));
                            assertEquals(
                                    from + " to " + to,
                                    expected,
                                    Computing.convertMinorUnits(10_000, from, to));
                        }
                    }
                    assertEquals("150.00", Computing.convert("1.00", "USD", "JPY"));
                    assertEquals("1.00", Computing.convert("150.00", "JPY", "USD"));
                    assertThrows(
                            IllegalArgumentException.class,
                            () -> Computing.convert("1.00", "BAD", "USD"));
                });
    }

    @Test
    public void missingRatesFailOnlyForNonzeroCrossCurrencyAmounts() throws Exception {
        withRate(
                ExchangeFixtures.pair(0),
                () -> {
                    assertEquals("0.01", Computing.convert("0.01", "GBP", "GBP"));
                    assertEquals("0.00", Computing.convert("0.00", "GBP", "CNY"));
                    assertThrows(
                            IllegalStateException.class,
                            () -> Computing.convert("0.01", "GBP", "CNY"));
                    assertEquals("unavailable", ExchangeRateForVariousCurrencies.getRateSource());
                });
    }

    @Test
    public void rateBoundaryRoundsPositiveAndNegativeHalfCentsConsistently() throws Exception {
        withRate(
                ExchangeFixtures.pair(10.5),
                () -> {
                    assertEquals("10.50", Computing.convert("1.00", "GBP", "CNY"));
                    assertEquals("1.00", Computing.convert("10.50", "CNY", "GBP"));
                    assertEquals("0.11", Computing.convert("0.01", "GBP", "CNY"));
                    assertEquals("-0.11", Computing.convert("-0.01", "GBP", "CNY"));
                    assertThrows(
                            ArithmeticException.class,
                            () -> Computing.convert("92233720368547758.07", "GBP", "CNY"));
                });
    }

    private static void withRate(ExchangeRate.DailySnapshot value, Runnable assertions)
            throws Exception {
        Field field = ExchangeRate.class.getDeclaredField("rates");
        field.setAccessible(true);
        Object previous = field.get(null);
        try {
            field.set(null, value);
            assertions.run();
        } finally {
            field.set(null, previous);
        }
    }
}
