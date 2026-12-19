package Model.ExternalAPI;

import java.util.Map;

public final class ExchangeFixtures {
    public static ExchangeRate.DailySnapshot pair(double rate) {
        return new ExchangeRate.DailySnapshot(
                rate > 0 ? Map.of("GBP", 1.0, "CNY", rate, "USD", 1.0) : Map.of(),
                "2026-10-16T00:00:00Z",
                rate > 0 ? "ecb" : "unavailable",
                rate > 0 ? "2026-10-16" : null,
                "2026-10-16T15:00:00Z");
    }
}
