package DatabaseService;

import static org.junit.Assert.*;

import DatabaseService.Model.Controller.InflationRatesData.InflationSeries;
import DatabaseService.Model.Controller.InflationRatesData.OfficialPrices.*;

import org.json.JSONObject;
import org.junit.*;

import java.math.BigDecimal;
import java.sql.*;
import java.time.YearMonth;
import java.util.*;
import java.util.concurrent.*;

/** Real transaction wrapper, synthetic source values and isolated shared H2 schema. */
public class InflationRefreshTest {
    private AtomicFinanceTransactionsTest.Fixture db;
    private String enabled;
    private static final String TABLE = InflationSeries.TABLE;

    @Before
    public void setup() throws Exception {
        enabled = System.getProperty("sumbrim.cluster.enabled");
        db = new AtomicFinanceTransactionsTest.Fixture();
        System.setProperty("sumbrim.cluster.enabled", "true");
        sql(
                "ALTER TABLE CLUSTER_OPERATIONS ADD CREATED_AT TIMESTAMP(6) DEFAULT"
                    + " CURRENT_TIMESTAMP(6)",
                "CREATE TABLE INFLATION_SERIES_LOCK(ID INT PRIMARY KEY)",
                "INSERT INTO INFLATION_SERIES_LOCK VALUES(1)",
                "CREATE TABLE ID_ALLOCATION_STATE(TABLE_NAME VARCHAR(200), HIGH_WATER INT)",
                "INSERT INTO ID_ALLOCATION_STATE VALUES('" + TABLE + "',0)",
                "CREATE TABLE ID_RECOVERY_RANGES(TABLE_NAME VARCHAR(200), FIRST_ID INT,LAST_ID"
                    + " INT)",
                "CREATE TABLE ID_RECORDER_" + TABLE + "(TABLE_ID INT PRIMARY KEY)",
                "CREATE TABLE "
                        + TABLE
                        + "(ID INT PRIMARY KEY, VARIOUS_CURRENCIES VARCHAR(3), DATE DATE,"
                        + " OBSERVED_THROUGH DATE, AIR_IN_VARIOUS_CURRENCIES DECIMAL(5,2),"
                        + " GENERATION UUID DEFAULT RANDOM_UUID(),"
                        + " UNIQUE(VARIOUS_CURRENCIES,DATE))");
    }

    @After
    public void reset() throws Exception {
        if (enabled == null) System.clearProperty("sumbrim.cluster.enabled");
        else System.setProperty("sumbrim.cluster.enabled", enabled);
        sql("DROP ALL OBJECTS");
    }

    private void sql(String... statements) throws Exception {
        try (Connection c = DriverManager.getConnection(db.url);
                Statement s = c.createStatement()) {
            s.execute("SET SCHEMA CANONICAL");
            for (String query : statements) s.execute(query);
        }
    }

    private Report rates(String... values) {
        var data = new TreeMap<YearMonth, BigDecimal>();
        for (int i = 0; i < values.length; i++)
            data.put(YearMonth.of(2026, 11).plusMonths(i), new BigDecimal(values[i]));
        return new Report(
                Map.of(
                        Feed.JPY,
                        new Series(Feed.JPY, data, "https://www.e-stat.go.jp/", "sample", null)),
                Set.of(Feed.CAD));
    }

    private String claim() throws Exception {
        return db.service().inflation(null, null).getString("claim");
    }

    private void elapse() throws Exception {
        sql(
                "UPDATE CLUSTER_RESULTS SET"
                    + " PAYLOAD=REGEXP_REPLACE(PAYLOAD,'\"next\":[0-9]+','\"next\":0')");
    }

    private long count(String predicate) throws Exception {
        return db.count("SELECT COUNT(*) FROM CANONICAL." + TABLE + " WHERE " + predicate);
    }

    @Test
    public void oneClaimSurvivesConcurrentStartupAndCrashes() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var ready = new CyclicBarrier(2);
            Callable<JSONObject> run =
                    () -> {
                        ready.await();
                        return db.service().inflation(null, null);
                    };
            var first = pool.submit(run);
            var second = pool.submit(run);
            var a = first.get(10, TimeUnit.SECONDS);
            var b = second.get(10, TimeUnit.SECONDS);
            assertNotEquals(a.has("claim"), b.has("claim"));
            String expired = (a.has("claim") ? a : b).getString("claim");
            elapse();
            String winner = claim();
            assertThrows(SQLException.class, () -> db.service().inflation(expired, rates("9.90")));
            var saved = db.service().inflation(winner, rates("2.50"));
            assertEquals(1, saved.getInt("updates"));
            assertTrue(saved.getLong("wait") > 86_390_000 && saved.getLong("wait") <= 86_400_000);
            assertFalse(db.service().inflation(null, null).has("claim"));
            assertThrows(SQLException.class, () -> db.service().inflation(winner, rates("3.00")));
            assertEquals(1, count("DATE='2026-11-15' AND AIR_IN_VARIOUS_CURRENCIES=2.5"));
        }
    }

    @Test
    public void revisionSplitsThenRejoinsSpanAndIdenticalRunPreservesRevision() throws Exception {
        var same = rates("1.00", "1.00", "1.00");
        db.service().inflation(claim(), same);
        assertEquals(1, count("OBSERVED_THROUGH='2027-01-15' AND ID=1"));
        elapse();
        db.service().inflation(claim(), rates("1.00", "-0.50", "1.00"));
        assertEquals(3, count("OBSERVED_THROUGH=DATE"));
        assertEquals(1, count("AIR_IN_VARIOUS_CURRENCIES=-0.5 AND DATE='2026-12-15'"));
        elapse();
        db.service().inflation(claim(), same);
        assertEquals(1, count("ID=1 AND OBSERVED_THROUGH='2027-01-15'"));
        assertEquals(2, db.count("SELECT COUNT(*) FROM CANONICAL.ID_RECORDER_" + TABLE));
        String revision = db.token();
        elapse();
        assertFalse(db.service().inflation(claim(), same).getBoolean("changed"));
        assertEquals(revision, db.token());
        assertTrue(revision.endsWith(":3"));
    }

    @Test
    public void manualEditsAndDeletionsWinEvenDuringFetch() throws Exception {
        db.service().inflation(claim(), rates("2.00", "3.00"));
        elapse();
        String lease = claim();
        var tx = db.service();
        tx.run(
                UUID.randomUUID().toString(),
                "test-owner",
                "a".repeat(64),
                "/editInflationRate",
                1,
                null,
                true,
                () -> {
                    assertTrue(InflationSeries.edit(1, 1.25, "JPY", "2026-11-15"));
                    assertTrue(InflationSeries.delete(2));
                    return new JSONObject();
                },
                db.token());
        assertFalse(tx.inflation(lease, rates("2.10", "3.10")).getBoolean("changed"));
        elapse();
        tx.inflation(claim(), rates("2.10", "3.10", "0.00"));
        assertEquals(1, count("AIR_IN_VARIOUS_CURRENCIES=1.25"));
        assertEquals(0, count("DATE='2026-12-15'"));
        assertEquals(1, count("DATE='2027-01-15' AND AIR_IN_VARIOUS_CURRENCIES=0"));
    }

    @Test
    public void preexistingConflictsAndIncompleteDownloadsRemainUntouched() throws Exception {
        sql(
                "INSERT INTO "
                        + TABLE
                        + " (ID,VARIOUS_CURRENCIES,DATE,AIR_IN_VARIOUS_CURRENCIES) VALUES"
                        + " (1,'JPY','2026-11-15',1.10)");
        for (int i = 0; i < 2; i++) {
            assertEquals(1, db.service().inflation(claim(), rates("1.20")).getInt("review"));
            elapse();
        }
        db.service().inflation(claim(), new Report(Map.of(), Set.of(Feed.JPY)));
        assertEquals(1, count("AIR_IN_VARIOUS_CURRENCIES=1.10"));
        assertTrue(db.token().endsWith(":0"));
    }

    @Test
    public void rejectedCommitRollsBackRowsIdsRevisionAndReceipt() throws Exception {
        String token = claim();
        db.gate.rejectBefore.set(true);
        assertThrows(
                SQLException.class, () -> db.service().inflation(token, rates("2.50", "3.00")));
        assertEquals(0, count("1=1"));
        assertEquals(0, db.count("SELECT HIGH_WATER FROM CANONICAL.ID_ALLOCATION_STATE"));
        assertEquals(1, db.count("SELECT COUNT(*) FROM CANONICAL.CLUSTER_OPERATIONS"));
        assertTrue(db.token().endsWith(":0"));
    }
}
