package com.colen.tempora.loggers.generic;

import java.io.File;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.Semaphore;

/** Reclaim large holes left by packing a backlog or expiring a large part of a compact log. */
final class DatabaseSpace {

    private static final long MIN_FREE_BYTES = 16L * 1024 * 1024;
    private static final Semaphore REBUILD = new Semaphore(1);

    private DatabaseSpace() {}

    // Run on an idle, autocommit connection. Never commit a writer's work on its behalf.
    static long reclaim(Connection conn) throws SQLException {
        if (!conn.getAutoCommit()) throw new SQLException("Space reclamation needs an idle connection");
        try (Statement st = conn.createStatement()) {
            File file;
            long size;
            boolean rebuild;
            try (ResultSet rs = st.executeQuery(
                "SELECT page_size, page_count, freelist_count, file FROM pragma_page_size, pragma_page_count,"
                    + " pragma_freelist_count, pragma_database_list WHERE name='main'")) {
                if (!rs.next()) return 0;
                long pageSize = rs.getLong(1);
                long pages = rs.getLong(2);
                long free = rs.getLong(3);
                // Keep small amounts of space for incoming events. Only rebuild if at least 25% is unused.
                rebuild = free * pageSize >= MIN_FREE_BYTES && free * 4 >= pages;
                size = pages * pageSize;
                file = new File(rs.getString(4));
            }

            // A reader arriving during the previous VACUUM may have kept the smaller database in the WAL.
            // Retry its checkpoint even though those free pages are no longer on the freelist.
            long before = file.length();
            if (!rebuild && before <= size) return 0;
            if (!REBUILD.tryAcquire()) return 0;
            try {
                // A full rebuild may need twice the current size in additional disk space.
                if (rebuild && file.getUsableSpace() < 2 * size) return 0;
                if (!checkpoint(st)) return 0;
                if (rebuild) {
                    st.execute("VACUUM");
                    checkpoint(st);
                }
                return Math.max(0, before - file.length());
            } finally {
                REBUILD.release();
            }
        }
    }

    private static boolean checkpoint(Statement st) throws SQLException {
        try (ResultSet rs = st.executeQuery("PRAGMA wal_checkpoint(TRUNCATE)")) {
            return rs.next() && rs.getInt(1) == 0;
        }
    }
}
