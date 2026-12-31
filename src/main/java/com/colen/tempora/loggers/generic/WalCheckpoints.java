package com.colen.tempora.loggers.generic;

import static com.colen.tempora.Tempora.LOG;

import java.io.File;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import com.colen.tempora.utils.DatabaseUtils;

/** Backup policy for one SQLite writer. Only called by its owner, between transactions. */
final class WalCheckpoints {

    private static final long MAX_WAL_BYTES = 2L * 1024 * 1024 * 1024;

    private final Connection connection;
    private final File wal;
    private int restorePages = -1;
    private boolean exceededLimit;
    private long retryAfter;

    WalCheckpoints(Connection connection, String loggerName) {
        this.connection = connection;
        wal = DatabaseUtils.databaseDir()
            .resolve(loggerName + ".db-wal")
            .toFile();
    }

    void update(boolean savingOff) {
        boolean paused = restorePages >= 0;
        if (!savingOff) {
            exceededLimit = false;
        } else if (paused && !exceededLimit && wal.length() >= MAX_WAL_BYTES) {
            // A forgotten /save-off must not let one writer fill the disk.
            exceededLimit = true;
            LOG.warn("{} reached 2 GiB. Resuming checkpoints even if a backup is still running.", wal.getName());
        }

        boolean pause = savingOff && !exceededLimit;
        if (pause == paused || System.currentTimeMillis() < retryAfter) return;

        try (Statement st = connection.createStatement()) {
            if (pause) {
                // Compact logs use 64 pages. Preserve the actual setting of each writer.
                int pages;
                try (ResultSet rs = st.executeQuery("PRAGMA wal_autocheckpoint")) {
                    if (!rs.next()) throw new SQLException("No SQLite auto-checkpoint threshold");
                    pages = rs.getInt(1);
                }
                st.execute("PRAGMA wal_autocheckpoint=0");
                restorePages = pages;
            } else {
                st.execute("PRAGMA wal_autocheckpoint=" + restorePages);
                restorePages = -1;
            }

            // Never wait for a reader while holding the shared Players.db lock. PASSIVE can succeed with
            // uncheckpointed frames, so compare the number of WAL frames with the number written back.
            try (ResultSet rs = st.executeQuery("PRAGMA wal_checkpoint(PASSIVE)")) {
                if (rs.next() && (rs.getInt(1) != 0 || rs.getInt(2) != rs.getInt(3))) {
                    LOG.warn("{} still has pending frames. Include its WAL in live backups.", wal.getName());
                }
            }
        } catch (SQLException e) {
            // Retry a failed setting change. A failed flush must not delay the next change of policy.
            if (pause != (restorePages >= 0)) retryAfter = System.currentTimeMillis() + 1000;
            LOG.warn("Could not complete the checkpoint change for {}.", wal.getName(), e);
        }
    }
}
