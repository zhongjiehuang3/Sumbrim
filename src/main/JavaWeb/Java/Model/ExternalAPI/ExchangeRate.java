package Model.ExternalAPI;

import org.json.JSONObject;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable daily reference quotes. Only the official ECB feed is accepted. */
public class ExchangeRate {
    public record UsdRates(double gbp, double cny, String updatedAt) {}

    public record DailySnapshot(
            Map<String, Double> values,
            String updatedAt,
            String source,
            String asOf,
            String fetchedAt) {
        public DailySnapshot {
            values = Map.copyOf(values);
        }

        public String sha256() {
            if (values.isEmpty()) return null;
            try {
                var digest = java.security.MessageDigest.getInstance("SHA-256");
                digest.update((source + "\n" + asOf + "\n").getBytes(StandardCharsets.UTF_8));
                for (var value : new java.util.TreeMap<>(values).entrySet())
                    digest.update(
                            (value.getKey() + ":" + Double.toHexString(value.getValue()) + "\n")
                                    .getBytes(StandardCharsets.UTF_8));
                return java.util.HexFormat.of().formatHex(digest.digest());
            } catch (java.security.NoSuchAlgorithmException unavailable) {
                throw new IllegalStateException("SHA-256 unavailable");
            }
        }
    }

    static record Attempt(long at, boolean succeeded) {
        boolean due(long now) {
            return now >= at && now - at >= (succeeded ? 3_600_000L : 900_000L);
        }
    }

    private static volatile DailySnapshot rates =
            new DailySnapshot(Map.of(), null, "unavailable", null, null);
    private static Attempt lastAttempt;
    private static boolean cacheLoaded;
    static final String ECB_URL = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml";

    public static double getUSDToGBP() {
        return rates.values().getOrDefault("GBP", 0.0);
    }

    public static double getUSDToCNY() {
        return rates.values().getOrDefault("CNY", 0.0);
    }

    public static UsdRates getLatestRates() {
        DailySnapshot s = rates;
        return new UsdRates(
                s.values().getOrDefault("GBP", 0.0),
                s.values().getOrDefault("CNY", 0.0),
                s.updatedAt());
    }

    public static Map<String, Double> getAllRates() {
        return rates.values();
    }

    public static DailySnapshot captureSnapshot() {
        return rates;
    }

    public static String getUpdatedAt() {
        return rates.updatedAt();
    }

    private static Path cachePath() {
        String configured =
                System.getProperty(
                        "sumbrim.exchangeRate.cache", System.getenv("SUMBRIM_EXCHANGE_RATE_CACHE"));
        if (configured != null && !configured.isBlank()) return Path.of(configured);
        String base = System.getProperty("catalina.base");
        if (base == null) {
            return null;
        }
        return Path.of(base, "work", "sumbrim-exchange-rates.json");
    }

    static Map<String, Double> validatedRates(JSONObject values) {
        Map<String, Double> result = new LinkedHashMap<>();
        if (values.length() > 200) throw new IllegalArgumentException("Invalid rates");
        for (String code : values.keySet()) {
            double value = values.getDouble(code);
            if (!code.matches("[A-Z]{3}")
                    || !Double.isFinite(value)
                    || value <= 0
                    || !Double.isFinite(1.0 / value))
                throw new IllegalArgumentException("Invalid rates");
            result.put(code, value);
        }
        for (String required :
                new String[] {"USD", "GBP", "CNY", "EUR", "JPY", "HKD", "AUD", "CAD", "CHF", "SGD"})
            if (!result.containsKey(required))
                throw new IllegalArgumentException("Incomplete rates");
        if (Math.abs(result.get("USD") - 1.0) > 0.00000001)
            throw new IllegalArgumentException("Invalid base rate");
        double ratio = result.get("CNY") / result.get("GBP");
        if (!Double.isFinite(ratio) || ratio <= 0 || !Double.isFinite(1.0 / ratio))
            throw new IllegalArgumentException("Invalid rates");
        return Map.copyOf(result);
    }

    static DailySnapshot validatedSnapshot(JSONObject stored, Instant now) {
        String source = stored.getString("source"),
                asOf = stored.getString("asOf"),
                fetched = stored.getString("fetchedAt"),
                updated = stored.getString("updatedAt");
        LocalDate day = LocalDate.parse(asOf);
        Instant fetchedAt = Instant.parse(fetched), updatedAt = Instant.parse(updated);
        if (!"ecb".equals(source)
                || !asOf.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")
                || day.isBefore(LocalDate.of(1999, 1, 1))
                || day.isAfter(now.atOffset(ZoneOffset.UTC).toLocalDate())
                || fetchedAt.isAfter(now.plusSeconds(300))
                || fetchedAt.isBefore(updatedAt)
                || !day.equals(updatedAt.atOffset(ZoneOffset.UTC).toLocalDate())
                || !updatedAt.equals(day.atStartOfDay().toInstant(ZoneOffset.UTC)))
            throw new IllegalArgumentException("Invalid reference metadata");
        return new DailySnapshot(
                validatedRates(stored.getJSONObject("conversion_rates")),
                updated,
                source,
                asOf,
                fetched);
    }

    private static void loadCache() {
        if (cacheLoaded) return;
        cacheLoaded = true;
        Path path = cachePath();
        if (path == null || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            byte[] cacheBytes;
            try (var input =
                    Files.newInputStream(
                            path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                cacheBytes = input.readNBytes(EcbDailyRates.MAX_BYTES + 1);
            }
            if (cacheBytes.length > EcbDailyRates.MAX_BYTES)
                throw new IOException("Cache too large");
            JSONObject stored = new JSONObject(new String(cacheBytes, StandardCharsets.UTF_8));
            long now = System.currentTimeMillis();
            if (stored.optInt("version", 0) != 2) return;
            JSONObject budgets = stored.optJSONObject("attempts");
            JSONObject value = budgets == null ? null : budgets.optJSONObject("ecb");
            if (value != null) {
                long at = value.getLong("at");
                if (at > 0 && at <= now)
                    lastAttempt = new Attempt(at, value.getBoolean("succeeded"));
            }
            JSONObject values = stored.optJSONObject("conversion_rates");
            if (values != null && !values.isEmpty() && "ecb".equals(stored.optString("source")))
                rates = validatedSnapshot(stored, Instant.ofEpochMilli(now));
        } catch (IOException | RuntimeException invalid) {
            System.err.println("Exchange-rate cache could not be loaded");
        }
    }

    /** A durable attempt record must exist before any provider request. */
    private static boolean saveCache() {
        Path path = cachePath();
        if (path == null) return false;
        Path temporary = null;
        try {
            Path parent = path.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            if (Files.isSymbolicLink(path)
                    || Files.exists(path, LinkOption.NOFOLLOW_LINKS)
                            && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Unsafe cache");
            DailySnapshot s = rates;
            JSONObject budgets =
                    new JSONObject()
                            .put(
                                    "ecb",
                                    new JSONObject()
                                            .put("at", lastAttempt.at())
                                            .put("succeeded", lastAttempt.succeeded()));
            JSONObject stored =
                    new JSONObject()
                            .put("version", 2)
                            .put("attempts", budgets)
                            .put("conversion_rates", s.values())
                            .put("updatedAt", s.updatedAt())
                            .put("source", s.source())
                            .put("asOf", s.asOf())
                            .put("fetchedAt", s.fetchedAt());
            temporary =
                    Files.createTempFile(
                            parent,
                            path.getFileName() + ".",
                            ".tmp",
                            java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                                    java.nio.file.attribute.PosixFilePermissions.fromString(
                                            "rw-------")));
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = StandardCharsets.UTF_8.encode(stored.toString());
                while (buffer.hasRemaining())
                    if (channel.write(buffer) <= 0) throw new IOException("Cache short write");
                channel.force(true);
            }
            // Never replace the durable gate non-atomically and then make an outbound request.
            Files.move(
                    temporary,
                    path,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            temporary = null;
            try (FileChannel directory = FileChannel.open(parent, StandardOpenOption.READ)) {
                directory.force(true);
            }
            return true;
        } catch (IOException | RuntimeException failure) {
            System.err.println("Exchange-rate cache could not be persisted");
            return false;
        } finally {
            if (temporary != null)
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                }
        }
    }

    private static DailySnapshot fetch() throws IOException {
        HttpURLConnection connection = null;
        try {
            connection =
                    (HttpURLConnection)
                            URI.create(ECB_URL).toURL().openConnection(java.net.Proxy.NO_PROXY);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(10000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Cache-Control", "no-cache");
            if (connection.getResponseCode() != 200) throw new IOException("Provider unavailable");
            byte[] bytes;
            try (var input = connection.getInputStream()) {
                bytes = input.readNBytes(EcbDailyRates.MAX_BYTES + 1);
            }
            if (bytes.length > EcbDailyRates.MAX_BYTES) throw new IOException("Response too large");
            return EcbDailyRates.parse(bytes, Instant.now());
        } catch (RuntimeException invalid) {
            throw new IOException("Provider snapshot is invalid");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    public static synchronized void getExchangeRate() {
        loadCache();
        long now = System.currentTimeMillis();
        if (lastAttempt != null && !lastAttempt.due(now)) return;
        lastAttempt = new Attempt(now, false);
        if (!saveCache()) return;
        try {
            DailySnapshot next = fetch();
            if (rates.asOf() != null && next.asOf().compareTo(rates.asOf()) < 0)
                throw new IOException("ECB publication predates the cache");
            rates = next;
            lastAttempt = new Attempt(now, true);
            saveCache();
        } catch (IOException | RuntimeException failure) {
            System.err.println(
                    "Exchange-rate refresh failed; retaining the previous daily reference"
                        + " snapshot");
        }
    }
}
