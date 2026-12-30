package DatabaseService.Model.Controller.InflationRatesData;

import DatabaseService.FinanceCluster;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;

/**
 * Scheduled work has its own non-user operation owner. Each receipt is appended in the same
 * transaction as its effect. No account, credential or HTTP operation is synthesized.
 */
final class InflationLog {
    private InflationLog() {}

    static final String CLAIM = "inflation/claim",
            DONE = "inflation/complete",
            MANUAL = "inflation/admin";
    private static final String OWNER = "system:inflation:v1";

    static Instant now(Connection db) throws SQLException {
        try (var s = db.createStatement();
                var r = s.executeQuery("SELECT CURRENT_TIMESTAMP(6)")) {
            if (!r.next()) throw new SQLException("Database clock unavailable");
            return r.getTimestamp(1).toInstant();
        }
    }

    private static String query() {
        return FinanceCluster.enabled()
                ? "SELECT r.PAYLOAD FROM CLUSTER_OPERATIONS o JOIN CLUSTER_RESULTS r ON"
                      + " r.OPERATION_ID=o.ID WHERE o.OWNER_KEY='" + OWNER + "' AND"
                      + " o.STATE='COMMITTED' AND "
                : "SELECT o.PAYLOAD FROM INFLATION_SYNC_LOG o WHERE ";
    }

    static JSONObject latest(Connection db, boolean completedOnly) throws SQLException {
        String filter = completedOnly ? "o.ENDPOINT=?" : "o.ENDPOINT IN (?,?)";
        try (var stmt =
                db.prepareStatement(
                        query() + filter + " ORDER BY o.CREATED_AT DESC,o.ENDPOINT DESC LIMIT 1")) {
            stmt.setString(1, DONE);
            if (!completedOnly) stmt.setString(2, CLAIM);
            try (var rows = stmt.executeQuery()) {
                if (rows.next()) {
                    return new JSONObject(rows.getString(1));
                }
                return new JSONObject();
            }
        }
    }

    static Set<String> overrides(Connection db) throws SQLException {
        Set<String> months = new HashSet<>();
        try (var stmt = db.prepareStatement(query() + "o.ENDPOINT=?")) {
            stmt.setString(1, MANUAL);
            try (var rows = stmt.executeQuery()) {
                while (rows.next()) {
                    var event = new JSONObject(rows.getString(1));
                    YearMonth through = YearMonth.parse(event.getString("through"));
                    for (YearMonth m = YearMonth.parse(event.getString("start"));
                            !m.isAfter(through);
                            m = m.plusMonths(1)) months.add(event.getString("currency") + m);
                }
            }
        }
        return months;
    }

    static void protect(Connection db, String currency, LocalDate start, LocalDate through)
            throws SQLException {
        append(
                db,
                MANUAL,
                new JSONObject()
                        .put("currency", currency)
                        .put("start", YearMonth.from(start).toString())
                        .put("through", YearMonth.from(through).toString()));
    }

    static void append(Connection db, String kind, JSONObject data) throws SQLException {
        String id = UUID.randomUUID().toString();
        String payload = data.toString();
        if (!FinanceCluster.enabled()) {
            insert(
                    db,
                    "INSERT INTO INFLATION_SYNC_LOG(ID,ENDPOINT,PAYLOAD) VALUES(?,?,?)",
                    id,
                    kind,
                    payload);
            return;
        }
        String hash;
        try {
            hash =
                    HexFormat.of()
                            .formatHex(
                                    MessageDigest.getInstance("SHA-256")
                                            .digest(
                                                    (kind + "\n" + payload)
                                                            .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        insert(
                db,
                "INSERT INTO CLUSTER_OPERATIONS(ID,OWNER_KEY,REQUEST_HASH,STATE,ENDPOINT)"
                    + " VALUES(?,?,?,'COMMITTED',?)",
                id,
                OWNER,
                hash,
                kind);
        insert(db, "INSERT INTO CLUSTER_RESULTS(OPERATION_ID,PAYLOAD) VALUES(?,?)", id, payload);
    }

    private static void insert(Connection db, String sql, String... fields) throws SQLException {
        try (var stmt = db.prepareStatement(sql)) {
            for (int i = 0; i < fields.length; i++) stmt.setString(i + 1, fields[i]);
            if (stmt.executeUpdate() != 1)
                throw new SQLException("Inflation receipt could not be recorded");
        }
    }
}
