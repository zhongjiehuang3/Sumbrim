package DatabaseService.Model.Controller;

import DatabaseService.ShardScope;
import org.json.JSONArray;
import org.json.JSONObject;
import java.sql.*;
import java.util.*;

/** Bounded-window merge of both logical schemas inside their original transaction. */
final class ShardedPage {
    // Both schemas can share one physical MySQL connection. Never keep a
    // streaming ResultSet open while switching to the other schema.
    static final int FETCH_WINDOW = 64;

    @FunctionalInterface
    interface Decoder {
        JSONObject decode(ResultSet result, int publicColumns) throws SQLException;
    }

    private record Order(String expression, boolean descending, boolean numeric, boolean text) {}

    private static List<Order> order(String value) {
        List<String> parts = new ArrayList<>();
        int start = 0, depth = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (c == ',' && depth == 0) {
                parts.add(value.substring(start, i));
                start = i + 1;
            }
        }
        parts.add(value.substring(start));
        List<Order> result = new ArrayList<>();
        for (String part : parts) {
            String expression = part.trim().replaceFirst("(?i)\\s+(ASC|DESC)$", "");
            boolean numeric =
                    expression.equalsIgnoreCase("ID")
                            || expression.toUpperCase(Locale.ROOT).contains("DECIMAL")
                            || expression.equalsIgnoreCase("AIR_IN_VARIOUS_CURRENCIES");
            result.add(
                    new Order(
                            expression,
                            part.trim().toUpperCase(Locale.ROOT).endsWith(" DESC"),
                            numeric,
                            !numeric && !expression.equalsIgnoreCase("DATE")));
        }
        return result;
    }

    private static void bind(PreparedStatement statement, List<Object> values) throws SQLException {
        for (int i = 0; i < values.size(); i++) statement.setObject(i + 1, values.get(i));
    }

    private static final class Cursor implements AutoCloseable {
        private record Row(JSONObject item, Object[] keys) {}

        final int node;
        final Connection connection;
        final String sql, keySql;
        final List<Object> parameters;
        final int windowSize;
        final long count;
        final List<Order> order;
        final Decoder decoder;
        List<Row> window = List.of();
        int next;
        long fetched;
        boolean exhausted, closed;
        Object[] keys;
        JSONObject item;

        Cursor(
                Connection connection,
                String columns,
                String from,
                List<Object> parameters,
                List<Order> order,
                Decoder decoder,
                long count,
                int pageSize)
                throws SQLException {
            node = ShardScope.nodeOf(connection);
            this.connection = connection;
            this.count = count;
            windowSize = Math.min(FETCH_WINDOW, pageSize);
            this.order = order;
            this.decoder = decoder;
            this.parameters = new ArrayList<>(parameters);
            boolean mysql = connection.getMetaData().getDatabaseProductName().contains("MySQL");
            StringBuilder projection = new StringBuilder(), ordering = new StringBuilder();
            for (int i = 0; i < order.size(); i++) {
                Order term = order.get(i);
                String expression =
                        term.text
                                ? (mysql
                                        ? "CAST(" + term.expression + " AS BINARY)"
                                        : "STRINGTOUTF8(" + term.expression + ")")
                                : term.expression;
                if (i > 0) projection.append(", ");
                projection.append(expression).append(" AS __shard_sort_").append(i);
                if (i > 0) ordering.append(", ");
                ordering.append("__shard_sort_")
                        .append(i)
                        .append(term.descending ? " DESC" : " ASC");
            }
            String suffix = projection + from + " ORDER BY " + ordering + " LIMIT ? OFFSET ?";
            sql = "SELECT " + columns + ", " + suffix;
            keySql = "SELECT " + suffix;
        }

        private Object[] sortKeys(ResultSet result, int columns) throws SQLException {
            Object[] values = new Object[order.size()];
            for (int i = 0; i < order.size(); i++) {
                int column = columns + i + 1;
                values[i] =
                        order.get(i).text
                                ? result.getBytes(column)
                                : order.get(i).numeric
                                        ? result.getBigDecimal(column)
                                        : result.getString(column);
            }
            return values;
        }

        private List<Row> fetch(long offset, int limit, boolean keysOnly) throws SQLException {
            List<Row> rows = new ArrayList<>(limit);
            try (PreparedStatement statement =
                    connection.prepareStatement(
                            keysOnly ? keySql : sql,
                            ResultSet.TYPE_FORWARD_ONLY,
                            ResultSet.CONCUR_READ_ONLY)) {
                // LIMIT already caps the JDBC buffer. Streaming would add session
                // configuration commands even for a one-row position lookup.
                bind(statement, parameters);
                statement.setInt(parameters.size() + 1, limit);
                statement.setLong(parameters.size() + 2, offset);
                try (ResultSet result = statement.executeQuery()) {
                    int publicColumns = result.getMetaData().getColumnCount() - order.size();
                    while (result.next()) {
                        JSONObject decoded = null;
                        if (!keysOnly) {
                            decoded = decoder.decode(result, publicColumns).put("databaseId", node);
                            if (decoded.has("generation"))
                                decoded.put(
                                        "recordKey",
                                        node
                                                + ":"
                                                + decoded.getInt("id")
                                                + ":"
                                                + decoded.getString("generation"));
                        }
                        rows.add(new Row(decoded, sortKeys(result, publicColumns)));
                    }
                }
            }
            return rows;
        }

        void positionAt(long offset) throws SQLException {
            List<Row> row = fetch(offset, 1, true);
            if (row.size() != 1) throw new SQLException("Page changed while locating its boundary");
            keys = row.get(0).keys;
        }

        private void fetchWindow() throws SQLException {
            List<Row> rows = fetch(fetched, windowSize, false);
            fetched = Math.addExact(fetched, rows.size());
            exhausted = rows.size() < windowSize || fetched >= count;
            window = rows;
            next = 0;
        }

        boolean advance() throws SQLException {
            if (closed) throw new SQLException("Pagination cursor is closed");
            if (next == window.size()) {
                window = List.of();
                if (!exhausted && fetched < count) fetchWindow();
                if (window.isEmpty()) {
                    item = null;
                    keys = null;
                    return false;
                }
            }
            Row row = window.get(next++);
            item = row.item;
            keys = row.keys;
            return true;
        }

        @Override
        public void close() throws SQLException {
            closed = true;
            window = List.of();
            item = null;
            keys = null;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static int compare(Cursor left, Cursor right) {
        for (int i = 0; i < left.order.size(); i++) {
            Object a = left.keys[i], b = right.keys[i];
            int value =
                    a == null
                            ? (b == null ? 0 : -1)
                            : b == null
                                    ? 1
                                    : a instanceof byte[] bytes
                                            ? Arrays.compareUnsigned(bytes, (byte[]) b)
                                            : ((Comparable) a).compareTo(b);
            if (value != 0)
                return left.order.get(i).descending
                        ? -Integer.signum(value)
                        : Integer.signum(value);
        }
        return Integer.compare(left.node, right.node);
    }

    // Partition the skipped prefix using the exact same ordering (including
    // schema tie-break) as the final merge. Each lookup closes its ResultSet
    // before switching catalogs on the shared physical connection.
    private static long seek(List<Cursor> cursors, long offset) throws SQLException {
        if (cursors.size() == 1) {
            cursors.get(0).fetched = offset;
            return 0;
        }
        if (cursors.size() != 2 || offset <= 2L * FETCH_WINDOW) return offset;
        Cursor a = cursors.get(0), b = cursors.get(1);
        long low = Math.max(0L, offset - b.count), high = Math.min(offset, a.count);
        while (low < high) {
            long i = low + (high - low) / 2;
            // i < high ensures both A[i] and B[offset-i-1] exist.
            a.positionAt(i);
            b.positionAt(offset - i - 1);
            if (compare(a, b) < 0) low = i + 1;
            else high = i;
        }
        a.fetched = low;
        b.fetched = offset - low;
        return 0;
    }

    static JSONObject read(
            Connection connection,
            String columns,
            String from,
            List<Object> parameters,
            String order,
            int page,
            int pageSize,
            Decoder decoder)
            throws SQLException {
        if (page < 1 || pageSize < 1 || pageSize > ReadData.MAX_PAGE_SIZE)
            throw new IllegalArgumentException("Page must be positive; pageSize must be 1–100.");
        long offset = Math.multiplyExact((long) page - 1, pageSize), total = 0;
        List<Connection> participants =
                from.contains("ANNUAL_INFLATION_RATES_IN_VARIOUS_CURRENCIES")
                        ? List.of(connection)
                        : ShardScope.connections(connection);
        Map<Connection, Long> sizes = new LinkedHashMap<>();
        for (Connection participant : participants) {
            try (PreparedStatement statement =
                    participant.prepareStatement("SELECT COUNT(*)" + from)) {
                bind(statement, parameters);
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) throw new SQLException("Count query returned no result.");
                    long count = result.getLong(1);
                    total = Math.addExact(total, count);
                    if (count > 0) sizes.put(participant, count);
                }
            }
        }
        JSONArray items = new JSONArray();
        List<Cursor> cursors = new ArrayList<>();
        PriorityQueue<Cursor> queue = new PriorityQueue<>(ShardedPage::compare);
        try {
            if (offset < total) {
                List<Order> terms = order(order);
                for (var participant : sizes.entrySet()) {
                    cursors.add(
                            new Cursor(
                                    participant.getKey(),
                                    columns,
                                    from,
                                    parameters,
                                    terms,
                                    decoder,
                                    participant.getValue(),
                                    pageSize));
                }
                long skip = seek(cursors, offset);
                for (Cursor cursor : cursors) if (cursor.advance()) queue.add(cursor);
                long seen = 0;
                while (!queue.isEmpty() && items.length() < pageSize) {
                    Cursor cursor = queue.remove();
                    if (seen++ >= skip) items.put(cursor.item);
                    if (items.length() < pageSize && cursor.advance()) queue.add(cursor);
                }
            }
        } finally {
            SQLException failure = null;
            for (Cursor cursor : cursors)
                try {
                    cursor.close();
                } catch (SQLException error) {
                    if (failure == null) failure = error;
                    else failure.addSuppressed(error);
                }
            if (failure != null) throw failure;
        }
        return new JSONObject()
                .put("items", items)
                .put("page", page)
                .put("pageSize", pageSize)
                .put("total", total)
                .put("hasNext", offset + items.length() < total)
                .put("status", "success");
    }
}
