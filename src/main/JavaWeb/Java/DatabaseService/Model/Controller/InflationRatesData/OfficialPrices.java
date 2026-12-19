package DatabaseService.Model.Controller.InflationRatesData;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

/** Source-specific checks for monthly headline year-on-year percentages. */
public final class OfficialPrices {
    private OfficialPrices() {}

    private static final String ABS =
            "https://www.abs.gov.au/statistics/economy/price-indexes-and-inflation/";
    private static final String JAPAN = "https://www.e-stat.go.jp/stat-search/";
    private static final String JP_LIST =
            JAPAN
                    + "files?tstat=000001243876&toukei=00200573&cycle=0&tclass1=000001243880&tclass2=000001243881&tclass3=000001243883&tclass4=000001243886&layout=datalist&page=1&tclass5val=0";

    public enum Feed {
        USD(
                "USD",
                "bls-cpi-u",
                "1914-01",
                "2026-11",
                "https://download.bls.gov/pub/time.series/cu/cu.data.1.AllItems"),
        GBP(
                "GBP",
                "ons",
                "1989-01",
                "2026-11",
                "https://www.ons.gov.uk/economy/inflationandpriceindices/timeseries/d7g7/mm23/data"),
        EUR(
                "EUR",
                "eurostat",
                "1997-01",
                "2026-11",
                "https://ec.europa.eu/eurostat/api/dissemination/statistics/1.0/data/prc_hicp_minr?lang=en&coicop18=TOTAL&geo=EA&unit=RCH_A"),
        CAD(
                "CAD",
                "statcan",
                "1915-01",
                "2026-11",
                "https://www150.statcan.gc.ca/t1/wds/rest/getDataFromVectorByReferencePeriodRange?vectorIds=41690973&startRefPeriod=1914-01-01&endReferencePeriod="),
        SGD(
                "SGD",
                "singstat",
                "1962-01",
                "2026-10",
                "https://tablebuilder.singstat.gov.sg/api/table/tabledata/M213781"),
        HKD(
                "HKD",
                "hk-composite",
                "1981-10",
                "2026-10",
                "https://www.censtatd.gov.hk/api/get.php?id=510-60001&lang=en&full_series=1"),
        JPY("JPY", "jp-all", "1971-01", "2026-10", JP_LIST),
        JPY_EARLY("JPY", "jp-ex-rent", "1947-08", "1970-12", JP_LIST),
        AUD(
                "AUD",
                "abs-cpi",
                "2025-04",
                "2026-10",
                ABS + "consumer-price-index-australia/latest-release"),
        AUD_EARLY(
                "AUD",
                "abs-indicator",
                "2018-09",
                "2025-03",
                ABS + "monthly-consumer-price-index-indicator/sep-2025/648401.xlsx"),
        BIS_GB("GBP", "bis-cpi", "1916-01", "1988-12", BIS_URL),
        BIS_HK("HKD", "bis-cpi", "1965-09", "1981-09", BIS_URL),
        BIS_CN("CNY", "bis-cpi", "1996-01", "2007-12", BIS_URL),
        BIS_CH("CHF", "bis-cpi", "1922-01", "1983-11", BIS_URL);
        final String currency, id, url;
        final YearMonth start, baseline;

        Feed(String currency, String id, String start, String baseline, String url) {
            this.currency = currency;
            this.id = id;
            this.start = YearMonth.parse(start);
            this.baseline = YearMonth.parse(baseline);
            this.url = url;
        }

        boolean historical() {
            return !name().equals(currency);
        }
    }

    static final String BIS_URL = "https://data.bis.org/static/bulk/WS_LONG_CPI_csv_col.zip";
    static final int MAX_BYTES = 5_000_000;
    static final DateTimeFormatter ENGLISH =
            new DateTimeFormatterBuilder()
                    .parseCaseInsensitive()
                    .appendPattern("uuuu MMM")
                    .toFormatter(Locale.ENGLISH);
    static final DateTimeFormatter COMPACT = DateTimeFormatter.ofPattern("uuuuMM", Locale.ROOT);

    @FunctionalInterface
    public interface Download {
        byte[] get(String url) throws Exception;
    }

    public record Series(
            Feed feed,
            NavigableMap<YearMonth, BigDecimal> values,
            String url,
            String sha256,
            String published) {
        public Series {
            values = Collections.unmodifiableNavigableMap(new TreeMap<>(values));
        }
    }

    public record Report(Map<Feed, Series> series, Set<Feed> failed, Map<Feed, Long> retryAfter) {
        public Report(Map<Feed, Series> series, Set<Feed> failed) {
            this(series, failed, Map.of());
        }
    }

    private static final class Deferred extends IOException {
        final long until;

        Deferred(int status, long until) {
            super("Official CPI HTTP " + status);
            this.until = until;
        }
    }

    static long retryAfter(String value, Instant now) {
        if (value == null) return 0;
        try {
            if (value.matches("[0-9]{1,10}"))
                return now.plusSeconds(Long.parseLong(value)).toEpochMilli();
            return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli();
        } catch (DateTimeException | ArithmeticException invalid) {
            return 0;
        }
    }

    static void check(boolean acceptable) {
        if (!acceptable) throw new IllegalArgumentException("Unexpected CPI series or format");
    }

    static byte[] download(String url) throws IOException {
        HttpURLConnection http = (HttpURLConnection) URI.create(url).toURL().openConnection();
        http.setConnectTimeout(8000);
        http.setReadTimeout(url.startsWith(Feed.CAD.url) ? 45000 : 15000);
        http.setInstanceFollowRedirects(false);
        http.setUseCaches(false);
        http.setRequestProperty("User-Agent", "Sumbrim/1.0 (+https://sumbrim.zhongjiehuang.com/)");
        http.setRequestProperty("Accept-Encoding", "identity");
        try {
            int code = http.getResponseCode();
            if (code != 200)
                throw new Deferred(
                        code, retryAfter(http.getHeaderField("Retry-After"), Instant.now()));
            if (http.getContentLengthLong() > MAX_BYTES) throw new IOException("Large CPI file");
            try (InputStream in = http.getInputStream()) {
                var out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                long deadline = System.nanoTime() + 25_000_000_000L;
                for (int n; (n = in.read(buffer)) >= 0; ) {
                    if (System.nanoTime() > deadline
                            || out.size() + n > MAX_BYTES
                            || Thread.currentThread().isInterrupted())
                        throw new InterruptedIOException();
                    out.write(buffer, 0, n);
                }
                return out.toByteArray();
            }
        } finally {
            http.disconnect();
        }
    }

    public static Report fetch(YearMonth current, JSONObject limits) throws InterruptedException {
        return fetch(current, OfficialPrices::download, limits);
    }

    /** Shared publications are requested at most once, including on rejection. */
    static Report fetch(YearMonth current, Download download, JSONObject limits)
            throws InterruptedException {
        var blocked = new EnumMap<Feed, Long>(Feed.class);
        var series = new EnumMap<Feed, Series>(Feed.class);
        var failed = EnumSet.noneOf(Feed.class);
        Map<String, byte[]> shared = new HashMap<>();
        Map<String, Exception> unavailable = new HashMap<>();
        Download once =
                url -> {
                    if (!url.equals(BIS_URL) && !url.equals(JP_LIST)) return download.get(url);
                    if (unavailable.containsKey(url)) throw unavailable.get(url);
                    if (!shared.containsKey(url)) {
                        try {
                            shared.put(url, download.get(url));
                        } catch (Exception failure) {
                            unavailable.put(url, failure);
                            throw failure;
                        }
                    }
                    return shared.get(url);
                };
        for (Feed feed : Feed.values()) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            long waitUntil = limits.optLong(feed.name(), 0);
            if (waitUntil > System.currentTimeMillis()) {
                blocked.put(feed, waitUntil);
                failed.add(feed);
                continue;
            }
            try {
                series.put(feed, read(feed, current, once));
            } catch (InterruptedException stop) {
                throw stop;
            } catch (Exception invalid) {
                failed.add(feed);
                if (invalid instanceof Deferred limit && limit.until > 0)
                    blocked.put(feed, limit.until);
                String detail =
                        invalid instanceof IOException
                                        && invalid.getMessage() != null
                                        && invalid.getMessage()
                                                .matches("Official CPI HTTP [0-9]{3}")
                                ? invalid.getMessage()
                                : invalid.getClass().getSimpleName();
                System.err.println("Sumbrim inflation deferred " + feed + " " + detail);
            }
        }
        return new Report(Map.copyOf(series), Set.copyOf(failed), Map.copyOf(blocked));
    }

    private static String unique(String page, String expression) {
        var match = Pattern.compile(expression).matcher(page);
        check(match.find());
        String value = match.group(1);
        check(!match.find());
        return value;
    }

    static Series read(Feed feed, YearMonth current, Download files) throws Exception {
        String url = feed.url, published = null;
        if (feed == Feed.CAD) url += current.atDay(1);
        if (feed == Feed.JPY || feed == Feed.JPY_EARLY) {
            String listing = new String(files.get(url), StandardCharsets.UTF_8);
            String label =
                    feed == Feed.JPY
                            ? "中分類指数　前年同月比（1971年1月～最新月）"
                            : "持家の帰属家賃を除く総合指数　前年同月比（1947年8月～最新月）";
            String row = unique(listing, Pattern.quote(label) + "([\\s\\S]{1,2000}?)</li>");
            String file =
                    unique(
                            row,
                            "href=\"/stat-search/file-download\\?statInfId=([0-9]{12})&(?:amp;)?fileKind=1\"");
            published =
                    LocalDate.parse(
                                    unique(
                                            row,
                                            "公開（更新）日[^\\n]{0,100}?([0-9]{4}-[0-9]{2}-[0-9]{2})"))
                            .toString();
            url = JAPAN + "file-download?statInfId=" + file + "&fileKind=1";
        }
        if (feed == Feed.AUD) {
            String listing = new String(files.get(url), StandardCharsets.UTF_8);
            String suffix =
                    unique(
                            listing,
                            "href=\"/statistics/economy/price-indexes-and-inflation/consumer-price-index-australia/([a-z]{3}-[0-9]{4})/640101\\.xlsx\"");
            url = ABS + "consumer-price-index-australia/" + suffix + "/640101.xlsx";
        }
        byte[] body = files.get(url);
        check(body.length > 0 && body.length <= MAX_BYTES);
        NavigableMap<YearMonth, BigDecimal> values = new TreeMap<>();
        switch (feed) {
            case USD -> us(new String(body, StandardCharsets.UTF_8), values);
            case GBP -> {
                var data = json(body);
                var meta = data.getJSONObject("description");
                check(
                        data.getString("uri")
                                        .equals(
                                                "/economy/inflationandpriceindices/timeseries/d7g7/mm23")
                                && meta.getString("title")
                                        .startsWith("CPI ANNUAL RATE 00: ALL ITEMS ")
                                && meta.getString("datasetId").equals("MM23"));
                published = date(meta.getString("releaseDate"));
                for (Object item : data.getJSONArray("months")) {
                    var row = (JSONObject) item;
                    check(row.getString("sourceDataset").equals("MM23"));
                    put(
                            values,
                            YearMonth.parse(row.getString("date"), ENGLISH),
                            row.getString("value"));
                }
            }
            case CAD -> {
                var response = new JSONArray(new String(body, StandardCharsets.UTF_8));
                check(
                        response.length() == 1
                                && response.getJSONObject(0).getString("status").equals("SUCCESS"));
                var data = response.getJSONObject(0).getJSONObject("object");
                check(
                        data.getLong("vectorId") == 41690973
                                && data.getLong("productId") == 18100004
                                && data.getInt("responseStatusCode") == 0);
                Map<YearMonth, BigDecimal> indices = new TreeMap<>();
                for (Object item : data.getJSONArray("vectorDataPoint")) {
                    var row = (JSONObject) item;
                    check(row.getInt("frequencyCode") == 6 && row.getInt("scalarFactorCode") == 0);
                    if (row.getInt("statusCode") != 0 || row.isNull("value")) continue;
                    var month = LocalDate.parse(row.getString("refPer"));
                    check(month.getDayOfMonth() == 1);
                    index(indices, YearMonth.from(month), row.get("value").toString());
                    String release = date(row.getString("releaseTime"));
                    if (published == null || release.compareTo(published) > 0) published = release;
                }
                annual(indices, values);
            }
            case EUR -> {
                var data = json(body);
                check(
                        "ESTAT".equals(data.getString("source"))
                                && "PRC_HICP_MINR"
                                        .equals(data.getJSONObject("extension").getString("id"))
                                && data.getJSONArray("id")
                                        .toList()
                                        .equals(
                                                List.of(
                                                        "freq",
                                                        "unit",
                                                        "coicop18",
                                                        "geo",
                                                        "time")));
                published = date(data.getString("updated"));
                var dims = data.getJSONObject("dimension");
                for (var entry :
                        Map.of("freq", "M", "unit", "RCH_A", "coicop18", "TOTAL", "geo", "EA")
                                .entrySet()) {
                    var axis = axis(dims, entry.getKey());
                    check(axis.length() == 1 && axis.getInt(entry.getValue()) == 0);
                }
                var time = axis(dims, "time");
                var points = data.getJSONObject("value");
                var flags = data.has("status") ? data.getJSONObject("status") : new JSONObject();
                for (String month : time.keySet()) {
                    String pos = Integer.toString(time.getInt(month));
                    if (!points.isNull(pos) && flags.optString(pos).isBlank())
                        put(values, YearMonth.parse(month), points.get(pos).toString());
                }
            }
            case SGD -> {
                var data = json(body).getJSONObject("Data");
                check(
                        data.getString("id").equals("M213781")
                                && data.getString("frequency").equals("Monthly")
                                && data.getString("adjustmentType")
                                        .equals("Non-seasonally Adjusted")
                                && data.getString("title")
                                        .startsWith(
                                                "Percent Change In Consumer Price Index (CPI) Over"
                                                    + " Corresponding Period Of Previous Year,"));
                published =
                        LocalDate.parse(
                                        data.getString("dataLastUpdated"),
                                        DateTimeFormatter.ofPattern("dd/MM/uuuu"))
                                .toString();
                for (Object item : data.getJSONArray("row")) {
                    var row = (JSONObject) item;
                    if (!"All Items".equals(row.getString("rowText"))) continue;
                    check("Per Cent".equals(row.getString("uoM")));
                    for (Object column : row.getJSONArray("columns")) {
                        var cell = (JSONObject) column;
                        put(
                                values,
                                YearMonth.parse(cell.getString("key"), ENGLISH),
                                cell.getString("value"));
                    }
                }
            }
            case HKD -> {
                var data = json(body);
                var header = data.getJSONObject("header");
                check(
                        header.getJSONObject("status").getInt("code") == 0
                                && header.getString("title")
                                        .startsWith("Consumer Price Indices (October 2019"));
                for (Object item : data.getJSONArray("dataSet")) {
                    var row = (JSONObject) item;
                    if (row.getString("freq").equals("M")
                            && row.getString("sv").equals("CC_CM_1920")
                            && row.getString("svDesc").equals("Year-on-year % change")
                            && !row.get("figure").toString().isBlank()) {
                        var month = YearMonth.parse(row.getString("period"), COMPACT);
                        if (!month.isBefore(feed.start))
                            put(values, month, row.get("figure").toString());
                    }
                }
            }
            case JPY, JPY_EARLY -> {
                String[] lines = new String(body, Charset.forName("windows-31j")).split("\\R");
                String code = feed == Feed.JPY ? "0001" : "0163";
                check(
                        lines[2].startsWith("類・品目符号(Group/Item code)," + code)
                                && lines[2].split(",")[1].equals(code));
                for (int i = 6; i < lines.length; i++) {
                    String[] columns = lines[i].split(",", 3);
                    if (!columns[0].matches("[0-9]{6}")) continue;
                    var month = YearMonth.parse(columns[0], COMPACT);
                    if (inScope(feed, month)) put(values, month, columns[1]);
                }
            }
            case AUD, AUD_EARLY -> AbsPrices.read(body, feed, values);
            default -> bis(body, feed, values);
        }
        check(
                !values.isEmpty()
                        && values.firstKey().equals(feed.start)
                        && values.lastKey().isBefore(current));
        if (feed.historical()) check(values.lastKey().equals(feed.baseline));
        else check(!values.lastKey().isBefore(feed.baseline.minusMonths(1)));
        for (YearMonth m = feed.start; !m.isAfter(values.lastKey()); m = m.plusMonths(1)) {
            check(
                    values.containsKey(m)
                            || feed == Feed.USD
                                    && (m.equals(YearMonth.of(2025, 10))
                                            || m.equals(YearMonth.of(2026, 10))));
        }
        return new Series(
                feed,
                values,
                url,
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body)),
                published);
    }

    private static JSONObject json(byte[] body) {
        return new JSONObject(new String(body, StandardCharsets.UTF_8));
    }

    private static String date(String raw) {
        return LocalDate.parse(raw.substring(0, 10)).toString();
    }

    private static JSONObject axis(JSONObject dimensions, String name) {
        return dimensions.getJSONObject(name).getJSONObject("category").getJSONObject("index");
    }

    static boolean inScope(Feed f, YearMonth m) {
        return !m.isBefore(f.start) && (!f.historical() || !m.isAfter(f.baseline));
    }

    static void put(Map<YearMonth, BigDecimal> data, YearMonth month, String raw) {
        check(raw.matches("-?[0-9]{1,3}(\\.[0-9]{1,2})?"));
        var rate = new BigDecimal(raw).setScale(2, RoundingMode.UNNECESSARY);
        check(
                rate.compareTo(BigDecimal.valueOf(-100)) > 0
                        && data.putIfAbsent(month, rate) == null);
    }

    private static void us(String input, Map<YearMonth, BigDecimal> values) {
        var indices = new TreeMap<YearMonth, BigDecimal>();
        input.lines()
                .filter(line -> line.startsWith("CUUR0000SA0"))
                .forEach(
                        line -> {
                            String[] cols = line.split("\t", -1);
                            if (!cols[0].trim().equals("CUUR0000SA0")
                                    || !cols[2].matches("M(0[1-9]|1[0-2])")) return;
                            String v = cols[3].trim();
                            if (!v.isEmpty() && !v.equals("-"))
                                index(
                                        indices,
                                        YearMonth.of(
                                                Integer.parseInt(cols[1]),
                                                Integer.parseInt(cols[2].substring(1))),
                                        v);
                        });
        annual(indices, values);
    }

    private static void index(Map<YearMonth, BigDecimal> indices, YearMonth m, String v) {
        check(v.matches("[0-9]{1,6}(\\.[0-9]{1,6})?"));
        var index = new BigDecimal(v);
        check(index.signum() > 0 && indices.putIfAbsent(m, index) == null);
    }

    static void annual(Map<YearMonth, BigDecimal> indices, Map<YearMonth, BigDecimal> values) {
        indices.forEach(
                (m, v) -> {
                    var old = indices.get(m.minusYears(1));
                    if (old != null)
                        put(
                                values,
                                m,
                                v.subtract(old)
                                        .movePointRight(2)
                                        .divide(old, 1, RoundingMode.HALF_UP)
                                        .toPlainString());
                });
    }

    private static void bis(byte[] body, Feed feed, Map<YearMonth, BigDecimal> values)
            throws IOException {
        try (var zip = new ZipInputStream(new ByteArrayInputStream(body))) {
            check(zip.getNextEntry().getName().equals("WS_LONG_CPI_csv_col.csv"));
            byte[] csv = zip.readNBytes(MAX_BYTES + 1);
            check(csv.length <= MAX_BYTES);
            String[] lines = new String(csv, StandardCharsets.UTF_8).split("\\R");
            String[] columns = lines[0].split(",", -1);
            check(lines[0].startsWith("FREQ,Frequency,REF_AREA,Reference area,UNIT_MEASURE,"));
            String country = feed.name().substring(4);
            for (String line : lines) {
                if (!line.startsWith("M,Monthly," + country + ",")) continue;
                // Quoted text in the BIS metadata can contain commas. Observations follow the
                // series key.
                int pos = line.indexOf(",M:" + country + ":771,");
                if (pos < 0) continue;
                String[] numbers =
                        line.substring(pos + (",M:" + country + ":771,").length()).split(",", -1);
                check(numbers.length == columns.length - 14);
                for (int i = 0; i < numbers.length; i++) {
                    if (numbers[i].isBlank() || !columns[i + 14].matches("[0-9]{4}-[0-9]{2}"))
                        continue;
                    YearMonth month = YearMonth.parse(columns[i + 14]);
                    if (inScope(feed, month)) {
                        check(numbers[i].matches("-?[0-9]{1,3}(\\.[0-9]{1,14})?"));
                        put(
                                values,
                                month,
                                new BigDecimal(numbers[i])
                                        .setScale(1, RoundingMode.HALF_UP)
                                        .toPlainString());
                    }
                }
            }
        }
    }
}
