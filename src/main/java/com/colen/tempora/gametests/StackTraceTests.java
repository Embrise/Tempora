package com.colen.tempora.gametests;

import java.io.File;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;

import net.minecraftforge.common.config.Configuration;

import org.jetbrains.annotations.NotNull;

import com.colen.tempora.Tempora;
import com.colen.tempora.loggers.block_change.BlockChangeEventInfo;
import com.colen.tempora.loggers.block_change.BlockChangeLogger;
import com.colen.tempora.loggers.generic.GenericEventInfo;
import com.colen.tempora.loggers.generic.LoggerDatabase;
import com.colen.tempora.utils.DatabaseUtils;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

// Block changes store the stack trace that made them, once per distinct trace under its own number in the trace table,
// so it can be shown however long ago and across restarts. [Trace] carries the whole trace to the client which prints
// it on click
@GameTestHolder(Tempora.MODID)
public class StackTraceTests {

    // Traces get read from the db so a restart loses nothing, a new logger on the same db (like after a restart) reads
    // the trace back. Once no event points at it pruning deletes it
    @GameTest
    public static void tracesSurviveRestartAndArePruned(GameTestHelper helper) throws Exception {
        String trace = "com.example.Machine#tick:42 -> com.example.Machine#breakBlock:7";
        deleteDatabaseFiles(TraceTestLogger.NAME);
        helper.afterTest(() -> deleteDatabaseFiles(TraceTestLogger.NAME));

        // Before the restart, a block change and its trace get written
        TraceTestLogger before = new TraceTestLogger();
        LoggerDatabase beforeDatabase = before.getDatabaseManager();
        beforeDatabase.genericConfig(throwawayConfig(helper));
        beforeDatabase.initialiseDatabase();
        BlockChangeEventInfo change = new BlockChangeEventInfo();
        change.timestamp = 1000;
        change.stackTraceHash = before.traceHash(trace);
        try {
            beforeDatabase.insertBatch(Collections.singletonList(change));
        } finally {
            beforeDatabase.shutdownDatabase();
        }

        // After, a new logger with nothing in memory reads the trace back from the db
        TraceTestLogger after = new TraceTestLogger();
        LoggerDatabase afterDatabase = after.getDatabaseManager();
        afterDatabase.genericConfig(throwawayConfig(helper));
        afterDatabase.initialiseDatabase();
        try {
            Connection conn = afterDatabase.getDBConn();
            List<? extends GenericEventInfo> events;
            try (Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT * FROM " + TraceTestLogger.NAME)) {
                events = after.generateQueryResults(rs);
            }
            helper.assertEquals(1L, events.size(), "events stored");
            after.loadExtras(events, conn);
            helper.assertEquals(
                trace,
                ((BlockChangeEventInfo) events.get(0)).getStackTrace(),
                "the trace after a restart");

            // Once the event's gone its trace goes too
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("DELETE FROM " + TraceTestLogger.NAME);
            }
            after.pruneTraces(conn);
            conn.commit();
            try (Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM StackTraces")) {
                rs.next();
                helper.assertEquals(0L, rs.getLong(1), "traces left once nothing refers to them");
            }
        } finally {
            afterDatabase.shutdownDatabase();
        }
        helper.succeed();
    }

    // Block change logger with its own db for the restart test. Never registered
    public static class TraceTestLogger extends BlockChangeLogger {

        static final String NAME = "TemporaTestTraceLogger";

        @Override
        public @NotNull String getLoggerName() {
            return NAME;
        }

        @Override
        public @NotNull String getShortName() {
            return "test_trace";
        }

        void pruneTraces(Connection conn) throws SQLException {
            pruneExtras(conn);
        }
    }

    // Helpers

    // Config for a logger the test makes, defaults only and never saved. Forge creates the file empty so it gets
    // deleted
    private static Configuration throwawayConfig(GameTestHelper helper) {
        File file = DatabaseUtils.databaseDir()
            .resolve("tempora_trace_test_" + helper.getOriginX() + "_" + helper.getOriginZ() + ".cfg")
            .toFile();
        helper.afterTest(file::delete);
        return new Configuration(file);
    }

    private static void deleteDatabaseFiles(String loggerName) {
        for (String suffix : new String[] { ".db", ".db-wal", ".db-shm" }) {
            File file = DatabaseUtils.databaseDir()
                .resolve(loggerName + suffix)
                .toFile();
            if (file.exists() && !file.delete()) {
                throw new IllegalStateException("Could not delete " + file);
            }
        }
    }
}
