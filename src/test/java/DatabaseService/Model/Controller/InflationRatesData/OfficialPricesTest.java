package DatabaseService.Model.Controller.InflationRatesData;

import static DatabaseService.Model.Controller.InflationRatesData.OfficialPrices.*;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.*;
import java.util.zip.*;

public class OfficialPricesTest {
    @Test
    public void indexGapsRevisionsAndDecimalRounding() {
        var first = YearMonth.of(2024, 4);
        var index = new HashMap<YearMonth, BigDecimal>();
        var annual = new TreeMap<YearMonth, BigDecimal>();
        index.put(first, new BigDecimal("200"));
        index.put(first.plusYears(1), new BigDecimal("199.9"));
        index.put(first.plusYears(2), new BigDecimal("199.9"));
        index.put(first.plusMonths(13), BigDecimal.ONE);
        annual(index, annual);
        assertEquals(new BigDecimal("-0.10"), annual.get(first.plusYears(1)));
        assertEquals(new BigDecimal("0.00"), annual.get(first.plusYears(2)));
        assertEquals(2, annual.size());
        index.put(first.plusYears(1), new BigDecimal("201.1"));
        annual.clear();
        annual(index, annual);
        assertEquals(new BigDecimal("0.60"), annual.get(first.plusYears(1)));
        assertEquals(new BigDecimal("-0.60"), annual.get(first.plusYears(2)));
    }

    @Test
    public void officialMonthlySeriesMustBeCompleteAndUnambiguous() throws Exception {
        var csv = new StringBuilder("series_id\tyear\tperiod\tvalue\tfootnote_codes\n");
        for (var month = YearMonth.of(1913, 1);
                month.isBefore(YearMonth.of(2026, 12));
                month = month.plusMonths(1)) {
            if (month.equals(YearMonth.of(2025, 10))) continue;
            csv.append("CUUR0000SA0   \t")
                    .append(month.getYear())
                    .append("\tM")
                    .append(month.toString().substring(5))
                    .append("\t100.0\t\n");
        }
        String text = csv + "CUUR0000SA0\t2026\tM13\t999\t\nCUSR0000SA0\t2026\tM11\t999\t\n";
        var current = YearMonth.of(2026, 12);
        var data = read(Feed.USD, current, url -> text.getBytes(StandardCharsets.UTF_8));
        assertEquals(1353, data.values().size());
        assertFalse(data.values().containsKey(YearMonth.of(2026, 10)));
        assertEquals(new BigDecimal("0.00"), data.values().lastEntry().getValue());
        for (String invalid :
                List.of(text + text, text.replace("2024\tM12", "2024\tM13"), "<html></html>"))
            assertThrows(
                    IllegalArgumentException.class,
                    () -> read(Feed.USD, current, url -> invalid.getBytes(StandardCharsets.UTF_8)));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        read(
                                Feed.USD,
                                current.minusMonths(1),
                                url -> text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void failureIsIsolatedAndSharedFilesAreFetchedOnce() throws Exception {
        var urls = new HashSet<String>();
        Report result =
                fetch(
                        YearMonth.of(2026, 12),
                        url -> {
                            assertTrue(url.startsWith("https://"));
                            assertTrue(urls.add(url));
                            assertFalse(
                                    url.matches(
                                            ".*(eastmoney|tradingeconomics|bfs.admin|stats.gov.cn).*"));
                            throw new IOException();
                        },
                        new org.json.JSONObject());
        assertTrue(result.series().isEmpty());
        assertEquals(EnumSet.allOf(Feed.class), result.failed());
        assertEquals(10, urls.size());
    }

    @Test
    public void fileDiscoveryCannotChooseAnotherHostOrAnotherIndicator() {
        String listing =
                "中分類指数　前年同月比（1971年1月～最新月） 公開（更新）日 2026-12-18<a"
                    + " href=\"https://example.org/stat-search/file-download?statInfId=000040482953&fileKind=1\"></a></li>";
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        read(
                                Feed.JPY,
                                YearMonth.of(2026, 12),
                                url -> {
                                    assertEquals(Feed.JPY.url, url);
                                    return listing.getBytes(StandardCharsets.UTF_8);
                                }));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        read(
                                Feed.AUD,
                                YearMonth.of(2026, 12),
                                url ->
                                        "<a href=\"/other/file.xlsx\">"
                                                .getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void longerOfficialRetryDelaysAreRespected() {
        var now = java.time.Instant.parse("2026-12-19T12:00:00Z");
        assertEquals(now.plusSeconds(172800).toEpochMilli(), retryAfter("172800", now));
        assertEquals(
                now.plusSeconds(172800).toEpochMilli(),
                retryAfter("Mon, 21 Dec 2026 12:00:00 GMT", now));
        assertEquals(0, retryAfter(null, now));
    }

    @Test
    public void workbookCannotLoadXmlEntities() throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("xl/workbook.xml"));
            zip.write(
                    "<!DOCTYPE x [<!ENTITY v SYSTEM 'file:///nonexistent'>]><x>&v;</x>"
                            .getBytes(StandardCharsets.UTF_8));
        }
        assertThrows(
                org.xml.sax.SAXException.class,
                () -> AbsPrices.read(out.toByteArray(), Feed.AUD_EARLY, new TreeMap<>()));
    }
}
