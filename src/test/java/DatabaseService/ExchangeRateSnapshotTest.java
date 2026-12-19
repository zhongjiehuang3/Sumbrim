package DatabaseService;

import static org.junit.Assert.*;

import Model.ExternalAPI.ExchangeRate;
import Model.Tools.Computing;
import Model.Tools.ExchangeRateForVariousCurrencies;

import org.junit.*;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Map;
import java.util.UUID;

public class ExchangeRateSnapshotTest {
    private java.lang.reflect.Field providerField;
    private Object oldProvider;

    @Before
    public void capture() throws Exception {
        providerField = ExchangeRate.class.getDeclaredField("rates");
        providerField.setAccessible(true);
        oldProvider = providerField.get(null);
    }

    @After
    public void restore() throws Exception {
        providerField.set(null, oldProvider);
    }

    private void provider(Map<String, Double> values, String timestamp) throws Exception {
        providerField.set(
                null,
                new ExchangeRate.DailySnapshot(
                        values,
                        timestamp,
                        values.isEmpty() ? "unavailable" : "ecb",
                        null,
                        timestamp));
    }

    private Connection connection() throws Exception {
        return DriverManager.getConnection("jdbc:h2:mem:fx_" + UUID.randomUUID(), "sa", "");
    }

    @Test
    public void reportPinsProviderMatrixAndDerivesCrossRateFromThatSameRefreshGeneration()
            throws Exception {
        provider(Map.of("USD", 1.0, "GBP", .5, "CNY", 5.0, "EUR", 2.0), "before");
        try (Connection a = connection();
                Connection b = connection();
                ShardScope scope = ShardScope.begin(Map.of(1, a, 2, b), 2)) {
            assertEquals("10.00", Computing.convert("1.00", "GBP", "CNY"));
            assertEquals("2.50", Computing.convert("1.00", "EUR", "CNY"));
            assertEquals("before", ExchangeRateForVariousCurrencies.getLastUpdatedAt());
            provider(Map.of("USD", 1.0, "GBP", .8, "CNY", 16.0, "EUR", 4.0), "after");
            assertEquals("10.00", Computing.convert("1.00", "GBP", "CNY"));
            assertEquals("5.00", Computing.convert("1.00", "USD", "CNY"));
            assertEquals("2.50", Computing.convert("1.00", "EUR", "CNY"));
            assertEquals("before", ExchangeRateForVariousCurrencies.getLastUpdatedAt());
        }
        assertEquals("20.00", Computing.convert("1.00", "GBP", "CNY"));
        assertEquals("16.00", Computing.convert("1.00", "USD", "CNY"));
    }

    @Test
    public void aMissingRateCannotAppearHalfwayThroughTheSameReport() throws Exception {
        provider(Map.of(), null);
        try (Connection a = connection();
                Connection b = connection();
                ShardScope scope = ShardScope.begin(Map.of(1, a, 2, b), 1)) {
            assertThrows(
                    Computing.ExchangeRateUnavailableException.class,
                    () -> Computing.convert("1.00", "GBP", "CNY"));
            provider(Map.of("USD", 1.0, "GBP", .5, "CNY", 5.0), "new");
            assertThrows(
                    Computing.ExchangeRateUnavailableException.class,
                    () -> Computing.convert("1.00", "GBP", "CNY"));
        }
        assertEquals("10.00", Computing.convert("1.00", "GBP", "CNY"));
    }
}
