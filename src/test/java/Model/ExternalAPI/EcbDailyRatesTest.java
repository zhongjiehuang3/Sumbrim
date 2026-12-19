package Model.ExternalAPI;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** Local parser/cache policy evidence. No provider network calls or live money fixtures. */
public class EcbDailyRatesTest {
    private static final Instant RECEIVED = Instant.parse("2026-11-12T14:00:00Z");

    private byte[] fixture() throws IOException {
        try (var input = getClass().getResourceAsStream("/fx/ecb-daily-2026-11-11.xml")) {
            assertNotNull(input);
            return input.readAllBytes();
        }
    }

    private ExchangeRate.DailySnapshot parse(String text) throws IOException {
        return EcbDailyRates.parse(text.getBytes(StandardCharsets.UTF_8), RECEIVED);
    }

    @Test
    public void officialDatedFixtureNormalisesEurToUsdWithoutInventingCurrentDate()
            throws Exception {
        var snapshot = EcbDailyRates.parse(fixture(), RECEIVED);
        assertEquals("ecb", snapshot.source());
        assertEquals("2026-11-11", snapshot.asOf());
        assertEquals(RECEIVED.toString(), snapshot.fetchedAt());
        assertEquals(30, snapshot.values().size());
        assertEquals(1.0, snapshot.values().get("USD"), 0);
        assertEquals(1.0 / 1.1127, snapshot.values().get("EUR"), 1e-14);
        assertEquals(
                7.4225 / 0.83618,
                snapshot.values().get("CNY") / snapshot.values().get("GBP"),
                1e-12);
        for (String code :
                new String[] {"USD", "GBP", "CNY", "EUR", "JPY", "HKD", "AUD", "CAD", "CHF", "SGD"})
            assertTrue(snapshot.values().get(code) > 0);
        assertThrows(UnsupportedOperationException.class, () -> snapshot.values().put("USD", 2.0));
    }

    @Test
    public void referenceHashIsContentBasedAndDoesNotChangeOnlyBecauseFetchTimeChanged()
            throws Exception {
        var one = EcbDailyRates.parse(fixture(), RECEIVED);
        var two = EcbDailyRates.parse(fixture(), RECEIVED.plusSeconds(3600));
        assertEquals(one.sha256(), two.sha256());
        assertNotEquals(one.fetchedAt(), two.fetchedAt());
        assertTrue(one.sha256().matches("[a-f0-9]{64}"));
    }

    @Test
    public void weekendCacheKeepsTheProviderReferenceDate() throws Exception {
        var snapshot = EcbDailyRates.parse(fixture(), Instant.parse("2026-11-15T12:00:00Z"));
        assertEquals("2026-11-11", snapshot.asOf());
        assertFalse(snapshot.updatedAt().startsWith("2026-11-15"));
    }

    @Test
    public void dtdEntitiesAndExternalResourcesAreRejected() throws Exception {
        String base = new String(fixture(), StandardCharsets.UTF_8);
        assertThrows(
                IOException.class,
                () ->
                        parse(
                                base.replace(
                                        "<gesmes:Envelope",
                                        "<!DOCTYPE x [<!ENTITY secret SYSTEM"
                                            + " 'file:///etc/passwd'>]><gesmes:Envelope")));
        assertThrows(
                IOException.class,
                () ->
                        parse(
                                base.replace(
                                        "<gesmes:Envelope",
                                        "<!DOCTYPE x SYSTEM"
                                            + " 'http://127.0.0.1:9/must-not-fetch'><gesmes:Envelope")));
        assertThrows(
                IOException.class, () -> parse(base.replace("rate='1.1127'", "rate='&secret;'")));
    }

    @Test
    public void missingDuplicateInvalidOrExcessiveRatePayloadsAreRejected() throws Exception {
        String base = new String(fixture(), StandardCharsets.UTF_8);
        assertThrows(
                IOException.class,
                () -> parse(base.replace("<Cube currency='USD' rate='1.1127'/>", "")));
        assertThrows(
                IOException.class,
                () -> parse(base.replace("<Cube currency='GBP' rate='0.83618'/>", "")));
        assertThrows(
                IOException.class,
                () ->
                        parse(
                                base.replace(
                                        "<Cube currency='USD' rate='1.1127'/>",
                                        "<Cube currency='USD' rate='1.1127'/><Cube currency='USD'"
                                            + " rate='2'/>")));
        for (String value : new String[] {"0", "-1", "NaN", "Infinity", "1e309"})
            assertThrows(
                    IOException.class,
                    () -> parse(base.replace("rate='1.1127'", "rate='" + value + "'")));
        assertThrows(
                IOException.class,
                () -> EcbDailyRates.parse(new byte[EcbDailyRates.MAX_BYTES + 1], RECEIVED));
    }

    @Test
    public void invalidFutureOrAmbiguousReferenceDatesAndStructureAreRejected() throws Exception {
        String base = new String(fixture(), StandardCharsets.UTF_8);
        for (String date : new String[] {"2026-11-13", "2026-02-30", "2026-1-1"})
            assertThrows(IOException.class, () -> parse(base.replace("2026-11-11", date)));
        assertThrows(
                IOException.class,
                () ->
                        parse(
                                base.replace(
                                        "http://www.ecb.int/vocabulary/2002-08-01/eurofxref",
                                        "https://untrusted.invalid/")));
        assertThrows(IOException.class, () -> parse(base + base));
        assertThrows(
                IOException.class,
                () ->
                        parse(
                                base.replace(
                                        "<Cube time='2026-11-11'>",
                                        "<Cube time='2026-11-11'><extra>")));
    }

    @Test
    public void failureAndSuccessGatesSurviveClockChanges() {
        var failure = new ExchangeRate.Attempt(1000, false);
        assertFalse(failure.due(900999));
        assertTrue(failure.due(901000));
        var success = new ExchangeRate.Attempt(1000, true);
        assertFalse(success.due(3600999));
        assertTrue(success.due(3601000));
        assertFalse(success.due(999));
    }

    @Test
    public void cacheRequiresRealSourceDateAndFetchedMetadata() throws Exception {
        var snapshot = EcbDailyRates.parse(fixture(), RECEIVED);
        JSONObject stored =
                new JSONObject()
                        .put("source", "ecb")
                        .put("asOf", snapshot.asOf())
                        .put("fetchedAt", snapshot.fetchedAt())
                        .put("updatedAt", snapshot.updatedAt())
                        .put("conversion_rates", snapshot.values());
        assertEquals(snapshot.sha256(), ExchangeRate.validatedSnapshot(stored, RECEIVED).sha256());
        for (String key : new String[] {"source", "asOf", "fetchedAt", "updatedAt"}) {
            JSONObject broken = new JSONObject(stored.toString());
            broken.remove(key);
            assertThrows(
                    RuntimeException.class, () -> ExchangeRate.validatedSnapshot(broken, RECEIVED));
        }
        assertThrows(
                RuntimeException.class,
                () ->
                        ExchangeRate.validatedSnapshot(
                                new JSONObject(stored.toString()).put("source", "exchangerate-api"),
                                RECEIVED));
        assertThrows(
                RuntimeException.class,
                () ->
                        ExchangeRate.validatedSnapshot(
                                new JSONObject(stored.toString())
                                        .put("fetchedAt", "2026-11-13T00:00:00Z"),
                                RECEIVED));
    }

    @Test
    public void anUnwritableAttemptCacheRetainsThePreviousQuoteAndDoesNotNeedANetworkFetch()
            throws Exception {
        var loaded = ExchangeRate.class.getDeclaredField("cacheLoaded");
        var rates = ExchangeRate.class.getDeclaredField("rates");
        var attempt = ExchangeRate.class.getDeclaredField("lastAttempt");
        for (var field : new java.lang.reflect.Field[] {loaded, rates, attempt})
            field.setAccessible(true);
        Object oldLoaded = loaded.get(null),
                oldRates = rates.get(null),
                oldAttempt = attempt.get(null);
        String cache = System.getProperty("sumbrim.exchangeRate.cache");
        java.nio.file.Path parentFile =
                java.nio.file.Files.createTempFile("fx-parent-is-file-", ".tmp");
        try {
            loaded.set(null, true);
            attempt.set(null, null);
            System.setProperty(
                    "sumbrim.exchangeRate.cache", parentFile.resolve("rates.json").toString());
            ExchangeRate.getExchangeRate(); // createDirectories fails before the fetch branch.
            assertSame(oldRates, rates.get(null));
            assertFalse(((ExchangeRate.Attempt) attempt.get(null)).due(System.currentTimeMillis()));
            assertFalse(java.nio.file.Files.exists(parentFile.resolve("rates.json")));
        } finally {
            loaded.set(null, oldLoaded);
            rates.set(null, oldRates);
            attempt.set(null, oldAttempt);
            if (cache == null) System.clearProperty("sumbrim.exchangeRate.cache");
            else System.setProperty("sumbrim.exchangeRate.cache", cache);
            java.nio.file.Files.deleteIfExists(parentFile);
        }
    }
}
