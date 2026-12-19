package Model.Tools;

import Model.ExternalAPI.ExchangeRate;
import Model.FixedTypes.Currencies;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

import java.util.TimerTask;

@WebListener
public class ExchangeRateForVariousCurrencies extends TimerTask implements ServletContextListener {
    private java.util.Timer timer;
    private static final ThreadLocal<ExchangeRate.DailySnapshot> PINNED = new ThreadLocal<>();

    public static double getGbpToCny() {
        var values = getProviderSnapshot().values();
        return values.isEmpty() ? 0 : values.get("CNY") / values.get("GBP");
    }

    public static String getRateSource() {
        return getProviderSnapshot().source();
    }

    public static String getLastUpdatedAt() {
        return getProviderSnapshot().updatedAt();
    }

    public static ExchangeRate.DailySnapshot getProviderSnapshot() {
        ExchangeRate.DailySnapshot pinned = PINNED.get();
        return pinned == null ? ExchangeRate.captureSnapshot() : pinned;
    }

    public static org.json.JSONObject discloseSource(org.json.JSONObject result, String source) {
        if ("ecb".equals(source)) {
            result.put("sourceName", "European Central Bank (ECB)")
                    .put(
                            "sourceUrl",
                            "https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html")
                    .put("sourceFreeOfCharge", true)
                    .put("modified", true)
                    .put(
                            "modification",
                            "Rates are calculated from ECB euro reference rates, converted to other"
                                + " currency bases or pairs, and values may be rounded.");
        }
        return result;
    }

    public static org.json.JSONObject referenceMetadata() {
        ExchangeRate.DailySnapshot provider = getProviderSnapshot();
        String asOf = provider.asOf(), fetched = provider.fetchedAt();
        boolean stale =
                asOf != null
                        && java.time.LocalDate.parse(asOf)
                                .isBefore(
                                        java.time.LocalDate.now(java.time.ZoneOffset.UTC)
                                                .minusDays(2));
        String source = provider.source();
        return discloseSource(
                new org.json.JSONObject()
                        .put("source", source)
                        .put("asOf", asOf == null ? org.json.JSONObject.NULL : asOf)
                        .put("fetchedAt", fetched == null ? org.json.JSONObject.NULL : fetched)
                        .put(
                                "referenceSha256",
                                provider.sha256() == null
                                        ? org.json.JSONObject.NULL
                                        : provider.sha256())
                        .put("referenceOnly", true)
                        .put("stale", stale),
                source);
    }

    public static final class RatePin implements AutoCloseable {
        private final ExchangeRate.DailySnapshot previous;
        private boolean closed;

        private RatePin(ExchangeRate.DailySnapshot previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (closed) return;
            if (previous == null) PINNED.remove();
            else PINNED.set(previous);
            closed = true;
        }
    }

    /** Freeze every conversion and its source metadata for the current request thread. */
    public static RatePin pinForTransaction() {
        ExchangeRate.DailySnapshot previous = PINNED.get();
        if (previous == null) PINNED.set(ExchangeRate.captureSnapshot());
        return new RatePin(previous);
    }

    @Override
    public void contextInitialized(ServletContextEvent event) {
        timer = new java.util.Timer("sumbrim-exchange-rates", true);
        // An hourly timer checks the persisted ECB fetch time; visits do not trigger
        // fetches.
        timer.schedule(new ExchangeRateForVariousCurrencies(), 0, 3600000);
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (timer != null) timer.cancel();
    }

    @Override
    public void run() {
        ExchangeRate.getExchangeRate();
    }

    public static double currencyConversion(
            String currencyCurrentChosen, double currencyAmount, String currencyType) {
        Currencies.valueOf(currencyCurrentChosen);
        Currencies.valueOf(currencyType);
        if (!Double.isFinite(currencyAmount))
            throw new IllegalArgumentException("Amount must be finite");
        if (currencyType.equals(currencyCurrentChosen) || currencyAmount == 0)
            return currencyAmount;
        var all = getProviderSnapshot().values();
        double from = all.getOrDefault(currencyType, 0.0),
                to = all.getOrDefault(currencyCurrentChosen, 0.0);
        if (from <= 0 || to <= 0) throw new Computing.ExchangeRateUnavailableException();
        double ratio = to / from;
        if (!Double.isFinite(ratio) || ratio <= 0)
            throw new Computing.ExchangeRateUnavailableException();
        double converted = currencyAmount * ratio;
        if (!Double.isFinite(converted))
            throw new ArithmeticException("Converted amount exceeds the supported range");
        return converted;
    }
}
