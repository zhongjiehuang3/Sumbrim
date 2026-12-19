package DatabaseService.Model.Controller.InflationRatesData;

import static DatabaseService.Model.Controller.InflationRatesData.OfficialPrices.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.sql.*;
import java.time.*;
import java.util.*;

/** All mutations here run inside the application's existing primary transaction. */
public final class InflationSync {
    private InflationSync() {}

    static final Duration INTERVAL = Duration.ofHours(24), LEASE = Duration.ofMinutes(15);

    public static JSONObject run(Connection db, String token, Report report) throws SQLException {
        InflationSeries.lock(db);
        Instant now = InflationLog.now(db);
        JSONObject last = InflationLog.latest(db, false);
        long due = last.optLong("next", 0);
        if (report == null) {
            if (now.toEpochMilli() < due)
                return new JSONObject().put("wait", due - now.toEpochMilli());
            String claim = UUID.randomUUID().toString();
            InflationLog.append(
                    db,
                    InflationLog.CLAIM,
                    new JSONObject()
                            .put("claim", claim)
                            .put("started", now.toEpochMilli())
                            .put("next", now.plus(LEASE).toEpochMilli()));
            return new JSONObject()
                    .put("claim", claim)
                    .put(
                            "limits",
                            InflationLog.latest(db, true)
                                    .optJSONObject("limits", new JSONObject()));
        }
        if (token == null || !token.equals(last.optString("claim")) || due <= now.toEpochMilli())
            throw new SQLException("Expired inflation lease");

        JSONObject previous = InflationLog.latest(db, true);
        var plan = new Plan(report, previous, InflationLog.overrides(db), now);
        boolean changed = InflationSeries.reconcile(db, plan);
        long next = last.getLong("started") + INTERVAL.toMillis();
        JSONObject limits = new JSONObject();
        report.retryAfter().forEach((feed, date) -> limits.put(feed.name(), date));
        var receipt =
                new JSONObject()
                        .put("limits", limits)
                        .put("run", token)
                        .put("next", next)
                        .put("checked", now.toString())
                        .put("series", plan.status)
                        .put("changes", plan.changes)
                        .put("held", plan.held)
                        .put("review", plan.review);
        InflationLog.append(db, InflationLog.DONE, receipt);
        return new JSONObject()
                .put("wait", next - now.toEpochMilli())
                .put("changed", changed)
                .put("updates", plan.changes.length())
                .put("review", plan.review.length())
                .put("failed", report.failed().size())
                .put("verified", plan.verified);
    }

    public static JSONObject publicStatus(Connection db) throws SQLException {
        JSONObject last = InflationLog.latest(db, true);
        return new JSONObject()
                .put("checked", last.optString("checked", ""))
                .put("series", last.optJSONObject("series", new JSONObject()));
    }

    static final class Plan {
        final JSONArray changes = new JSONArray(), review = new JSONArray();
        final JSONObject status;
        final Set<String> held = new TreeSet<>(), manual;
        final Report report;
        final Instant now;
        int verified;

        Plan(Report report, JSONObject previous, Set<String> manual, Instant now) {
            this.report = report;
            this.manual = manual;
            this.now = now;
            status = previous.optJSONObject("series", new JSONObject());
            for (Object key : previous.optJSONArray("held", new JSONArray()))
                held.add((String) key);
        }

        void apply(Map<String, NavigableMap<YearMonth, BigDecimal>> months) {
            // Review the entire stored history even when a source is paused or unavailable.
            months.forEach(
                    (currency, history) -> {
                        Model.FixedTypes.Currencies.valueOf(currency);
                        history.forEach(
                                (month, value) -> {
                                    if (month.isAfter(YearMonth.from(now.atZone(ZoneOffset.UTC)))
                                            || value.compareTo(BigDecimal.valueOf(-100)) < 0)
                                        review.put(currency + month);
                                });
                    });
            for (Feed f : Feed.values()) {
                String key = f.name();
                var meta = status.optJSONObject(key, new JSONObject());
                status.put(key, meta.put("currency", f.currency).put("id", f.id));
                Series source = report.series().get(f);
                if (source == null) {
                    meta.put("state", "unavailable");
                    continue;
                }
                var actual = months.getOrDefault(f.currency, new TreeMap<>());
                var last = source.values().lastKey();
                var previous =
                        meta.has("through") ? YearMonth.parse(meta.getString("through")) : null;
                if (previous != null && last.isBefore(previous)) {
                    meta.put("state", "lagging");
                    continue;
                }
                int pending = 0, corrections = 0, overridden = 0;
                var fixes = new TreeMap<YearMonth, BigDecimal>();
                for (var observation : source.values().entrySet()) {
                    YearMonth m = observation.getKey();
                    String monthKey = f.currency + m;
                    BigDecimal prior = actual.get(m), official = observation.getValue();
                    if (manual.contains(monthKey)) {
                        overridden++;
                        continue;
                    }
                    if (official.equals(prior)) {
                        held.remove(monthKey);
                        verified++;
                        continue;
                    }
                    boolean gap =
                            f == Feed.USD
                                    && (m.equals(YearMonth.of(2025, 10))
                                            || m.equals(YearMonth.of(2026, 10)));
                    boolean first = previous == null || m.isAfter(previous);
                    // Unknown pre-automation differences and deletions must never become an
                    // automatic correction just because a second check sees the same conflict.
                    if (first && (prior != null || (!m.isAfter(f.baseline) && !gap)))
                        held.add(monthKey);
                    if (held.contains(monthKey)
                            || prior == null && !first && !gap
                            || official.abs().compareTo(BigDecimal.valueOf(100)) >= 0
                            || prior != null
                                    && prior.subtract(official)
                                                    .abs()
                                                    .compareTo(BigDecimal.valueOf(2))
                                            > 0) {
                        review.put(monthKey);
                        pending++;
                        continue;
                    }
                    if (prior != null) corrections++;
                    fixes.put(m, official);
                }
                // An index rebase or reclassification requires review before bulk replacement.
                if (corrections > 12) {
                    fixes.keySet().forEach(m -> review.put(f.currency + m));
                    pending += fixes.size();
                    fixes.clear();
                }
                if (!fixes.isEmpty()) months.put(f.currency, actual);
                fixes.forEach(
                        (m, value) -> {
                            var old = actual.put(m, value);
                            changes.put(
                                    new JSONObject()
                                            .put("feed", key)
                                            .put("month", m.toString())
                                            .put("before", old == null ? JSONObject.NULL : old)
                                            .put("after", value));
                        });
                meta.put(
                                "state",
                                pending > 0
                                        ? "review"
                                        : last.isBefore(f.baseline) ? "lagging" : "checked")
                        .put("from", f.start.toString())
                        .put("through", last.toString())
                        .put("published", source.published())
                        .put("checked", now.toString())
                        .put("url", source.url())
                        .put("sha256", source.sha256())
                        .put("manual", overridden)
                        .put("pending", pending)
                        .put("count", source.values().size());
            }
        }
    }
}
