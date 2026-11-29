package com.colen.tempora.loggers.generic;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

import org.sqlite.Function;

/** A small ordinary write table and independently compressed groups, in the same SQLite transaction domain. */
final class CompactEvents {

    static final String RECENT = "TemporaRecent";
    static final String BLOCKS = "TemporaBlocksV1";
    static final int ROWS = 512;
    private static final int SOFT_LIMIT = 1024 * 1024;
    private static final int MAX_BYTES = 2 * SOFT_LIMIT;
    private final String candidates;
    private final String selectRows;
    private final String packedRows;
    private final String names;

    static void readers(Connection conn) throws SQLException {
        Function.create(conn, "ieee754_from_blob", new Function() {

            @Override
            protected void xFunc() throws SQLException {
                byte[] bits = value_blob(0);
                if (bits == null || bits.length != 8) throw new SQLException("Invalid binary64");
                result(
                    ByteBuffer.wrap(bits)
                        .getDouble());
            }
        }, 1, Function.FLAG_DETERMINISTIC);
        Function.create(conn, "sqlar_uncompress", new Function() {

            @Override
            protected void xFunc() throws SQLException {
                int size = value_int(1);
                byte[] data = value_blob(0);
                if (size < 0 || size > MAX_BYTES || data == null) throw new SQLException("Invalid event block size");
                if (size == data.length) {
                    result(data);
                    return;
                }
                Inflater inflater = new Inflater();
                try {
                    inflater.setInput(data);
                    byte[] raw = new byte[size];
                    if (inflater.inflate(raw) != size || !inflater.finished() || inflater.getRemaining() != 0) {
                        throw new SQLException("Incomplete event block");
                    }
                    result(raw);
                } catch (DataFormatException e) {
                    throw new SQLException("Damaged event block", e);
                } finally {
                    inflater.end();
                }
            }
        }, 2, Function.FLAG_DETERMINISTIC);
    }

    CompactEvents(Connection conn, String table) throws SQLException {
        readers(conn);
        Function.create(conn, "ieee754_to_blob", new Function() {

            @Override
            protected void xFunc() throws SQLException {
                result(
                    ByteBuffer.allocate(8)
                        .putDouble(value_double(0))
                        .array());
            }
        }, 1, Function.FLAG_DETERMINISTIC);
        List<String> columns = new ArrayList<>();
        List<String> encoded = new ArrayList<>();
        List<String> decoded = new ArrayList<>();
        List<String> eligible = new ArrayList<>();
        try (Statement st = conn.createStatement()) {
            if (!isCompact(conn)) {
                // Preserve external views of the public name. Keep the original indexes on the small write table.
                st.execute("PRAGMA legacy_alter_table=ON");
                try {
                    st.execute("ALTER TABLE " + table + " RENAME TO " + RECENT);
                } finally {
                    st.execute("PRAGMA legacy_alter_table=OFF");
                }
                st.execute(
                    "CREATE TABLE " + BLOCKS
                        + "(lastID INTEGER PRIMARY KEY, oldest INTEGER NOT NULL, newest INTEGER NOT NULL,"
                        + " size INTEGER NOT NULL, data BLOB NOT NULL)");
                st.execute("CREATE INDEX compactExpiry ON " + BLOCKS + "(oldest)");
            }
            try (ResultSet rs = st.executeQuery("PRAGMA table_info(" + RECENT + ")")) {
                while (rs.next()) {
                    String name = rs.getString("name");
                    String col = "\"" + name.replace("\"", "\"\"") + "\"";
                    String val = "json_extract(j.value,'$[" + columns.size() + "]')";
                    columns.add(col);
                    switch (rs.getString("type")) {
                        case "INTEGER" -> {
                            encoded.add(col);
                            decoded.add("CAST(" + val + " AS INTEGER) AS " + col);
                            eligible.add("typeof(" + col + ")='integer'");
                        }
                        case "REAL" -> {
                            encoded.add("hex(ieee754_to_blob(" + col + "))");
                            decoded.add("CAST(ieee754_from_blob(unhex(" + val + ")) AS REAL) AS " + col);
                            eligible.add("typeof(" + col + ")='real'");
                        }
                        case "TEXT" -> {
                            encoded.add("hex(" + col + ")");
                            decoded.add("CAST(unhex(" + val + ") AS TEXT) AS " + col);
                            eligible.add("typeof(" + col + ")='text' AND length(CAST(" + col + " AS BLOB))<=65536");
                        }
                        case "BLOB" -> {
                            // BLOB-affinity NBT holds both text sentinels and binary data. Hex also preserves NULs.
                            encoded
                                .add("(CASE typeof(" + col + ") WHEN 'blob' THEN 'b' ELSE 't' END)||hex(" + col + ")");
                            String bytes = "unhex(substr(" + val + ",2))";
                            decoded.add(
                                "CASE substr(" + val
                                    + ",1,1) WHEN 'b' THEN "
                                    + bytes
                                    + " ELSE CAST("
                                    + bytes
                                    + " AS TEXT) END AS "
                                    + col);
                            eligible.add(
                                "typeof(" + col + ") IN ('blob','text') AND length(CAST(" + col + " AS BLOB))<=65536");
                        }
                        default -> throw new SQLException("Unknown compact event column type for " + col);
                    }
                }
            }
            names = String.join(",", columns);
            candidates = String.join(" AND ", eligible);
            selectRows = "SELECT eventID,timestamp,json_array(" + String
                .join(",", encoded) + ") FROM " + RECENT + " WHERE " + candidates + " ORDER BY eventID LIMIT " + ROWS;
            packedRows = "SELECT " + String.join(",", decoded)
                + " FROM "
                + BLOCKS
                + " b, json_each(CAST(sqlar_uncompress(b.data,b.size) AS TEXT)) j";
            String view = "CREATE VIEW " + table
                + " AS SELECT "
                + names
                + " FROM "
                + RECENT
                + " UNION ALL "
                + packedRows;
            try (PreparedStatement schema = conn.prepareStatement("SELECT sql FROM sqlite_schema WHERE name=?")) {
                schema.setString(1, table);
                try (ResultSet rs = schema.executeQuery()) {
                    if (rs.next()) {
                        if (!view.equals(rs.getString(1)))
                            throw new SQLException("Incompatible compact schema: " + table);
                        return;
                    }
                }
            }
            st.execute(view);
        }
    }

    static boolean isCompact(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
            ResultSet rs = st
                .executeQuery("SELECT 1 FROM sqlite_schema WHERE type='table' AND name='" + BLOCKS + "'")) {
            return rs.next();
        }
    }

    static String nextID() {
        return "max(coalesce((SELECT max(eventID) FROM " + RECENT
            + "),0),coalesce((SELECT max(lastID) FROM "
            + BLOCKS
            + "),0))+1";
    }

    // The caller commits or rolls back BOTH the block and removal of its source rows.
    boolean pack(Connection conn) throws SQLException {
        long last = 0, oldest = Long.MAX_VALUE, newest = Long.MIN_VALUE;
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        raw.write('[');
        int count = 0;
        boolean full = false;
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(selectRows)) {
            while (rs.next()) {
                byte[] row = rs.getBytes(3);
                if (count > 0 && raw.size() + row.length > SOFT_LIMIT) {
                    full = true;
                    break;
                }
                if (count++ > 0) raw.write(',');
                raw.write(row, 0, row.length);
                last = rs.getLong(1);
                oldest = Math.min(oldest, rs.getLong(2));
                newest = Math.max(newest, rs.getLong(2));
            }
        }
        if (count < ROWS && !full) return false;
        raw.write(']');
        if (raw.size() > MAX_BYTES) throw new SQLException("Event block exceeds read limit");
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(compressed)) {
            raw.writeTo(out);
        } catch (IOException e) {
            throw new SQLException("Cannot compress events", e);
        }
        try (PreparedStatement add = conn.prepareStatement("INSERT INTO " + BLOCKS + " VALUES (?,?,?,?,?)");
            PreparedStatement remove = conn
                .prepareStatement("DELETE FROM " + RECENT + " WHERE eventID<=? AND " + candidates)) {
            add.setLong(1, last);
            add.setLong(2, oldest);
            add.setLong(3, newest);
            add.setInt(4, raw.size());
            add.setBytes(5, (compressed.size() < raw.size() ? compressed : raw).toByteArray());
            add.executeUpdate();
            remove.setLong(1, last);
            if (remove.executeUpdate() != count) throw new SQLException("Source rows changed during compression");
        }
        return true;
    }

    boolean pruneBlock(Connection conn, long cutoff) throws SQLException {
        try (PreparedStatement find = conn
            .prepareStatement("SELECT lastID,newest FROM " + BLOCKS + " WHERE oldest<? ORDER BY oldest LIMIT 1")) {
            find.setLong(1, cutoff);
            long id, newest;
            try (ResultSet rs = find.executeQuery()) {
                if (!rs.next()) return false;
                id = rs.getLong(1);
                newest = rs.getLong(2);
            }
            if (newest >= cutoff) {
                // A block can straddle the cutoff, even after a clock adjustment. Restore only its surviving rows.
                try (PreparedStatement keep = conn.prepareStatement(
                    "INSERT INTO " + RECENT
                        + " ("
                        + names
                        + ") SELECT * FROM ("
                        + packedRows
                        + " WHERE b.lastID=?) WHERE timestamp>=?")) {
                    keep.setLong(1, id);
                    keep.setLong(2, cutoff);
                    keep.executeUpdate();
                }
            }
            try (PreparedStatement remove = conn.prepareStatement("DELETE FROM " + BLOCKS + " WHERE lastID=?")) {
                remove.setLong(1, id);
                remove.executeUpdate();
            }
            return true;
        }
    }
}
