package com.colen.tempora.gametests;

import static com.colen.tempora.gametests.PositionalLoggerTests.assertCount;
import static com.colen.tempora.gametests.TestSupport.eventsNear;

import java.io.File;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraftforge.common.config.Configuration;

import org.jetbrains.annotations.NotNull;

import com.colen.tempora.Tempora;
import com.colen.tempora.TemporaEvents;
import com.colen.tempora.config.Config;
import com.colen.tempora.enums.LoggerEventType;
import com.colen.tempora.loggers.entity_position.EntityPositionEventInfo;
import com.colen.tempora.loggers.entity_position.EntityPositionLogger;
import com.colen.tempora.loggers.generic.GenericGlobalLogger;
import com.colen.tempora.loggers.generic.GenericLogger;
import com.colen.tempora.loggers.generic.GenericPositionalLogger;
import com.colen.tempora.loggers.generic.GlobalEventInfo;
import com.colen.tempora.loggers.generic.LoggerDatabase;
import com.colen.tempora.loggers.generic.NameColumns;
import com.colen.tempora.loggers.generic.PlayerIDs;
import com.colen.tempora.loggers.generic.PositionalEventInfo;
import com.colen.tempora.loggers.generic.column.Column;
import com.colen.tempora.loggers.generic.column.ColumnDef;
import com.colen.tempora.loggers.generic.column.ColumnType;
import com.colen.tempora.loggers.generic.column.names.NamePart;
import com.colen.tempora.loggers.generic.column.names.NameRole;
import com.colen.tempora.loggers.generic.column.names.lookups.AchievementNames;
import com.colen.tempora.loggers.generic.column.names.lookups.ItemNames;
import com.colen.tempora.loggers.generic.column.names.lookups.MobNames;
import com.colen.tempora.loggers.player_block_break.PlayerBlockBreakEventInfo;
import com.colen.tempora.utils.DatabaseUtils;
import com.colen.tempora.utils.PlayerUtils;
import com.colen.tempora.utils.ReflectionUtils;
import com.colen.tempora.utils.ResolvedNames;
import com.colen.tempora.utils.TextFilter;
import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.TestPos;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;

// What happens to data already in a db, schema migration when a logger opens it and pruning. Also how players and mobs
// are stored, as numbers from Players.db and the Mobs table
@GameTestHolder(Tempora.MODID)
public class DatabaseTests {

    // Migration

    private static MigrationTestLogger compactLogger(String name) {
        return new MigrationTestLogger() {

            @Override
            protected boolean compactEvents() {
                return true;
            }

            @Override
            public @NotNull String getLoggerName() {
                return name;
            }
        };
    }

    @GameTest
    public static void compactEventsSurviveRestartAndKeepIDs(GameTestHelper helper) throws Exception {
        MigrationTestLogger logger = compactLogger("TemporaTestCompactLogger");
        String table = logger.getLoggerName();
        deleteDatabaseFiles(table);
        helper.afterTest(() -> deleteDatabaseFiles(table));
        LoggerDatabase database = logger.getDatabaseManager();
        database.genericConfig(throwawayConfig(helper));
        database.initialiseDatabase();
        try {
            List<MigrationTestEvent> events = new ArrayList<>();
            for (int i = 0; i < 512; i++) {
                MigrationTestEvent event = new MigrationTestEvent();
                event.count = i;
                event.x = Math.nextUp(0.1);
                event.note = i == 0 ? "314" : "before\u0000after";
                events.add(event);
            }
            // Exercise a backup on this test database without toggling world saving for other tests.
            database.updateCheckpoints(true);
            database.insertBatch(events);
            database.updateCheckpoints(true);
            helper.assertEquals(0, checkpointPages(database), "checkpoints stay paused during packing");
            try (Connection read = database.getReadOnlyConnection(); Statement st = read.createStatement()) {
                helper.assertEquals(1, count(st, "TemporaBlocksV1", "1=1"), "sealed block");
                helper.assertEquals(0, count(st, "TemporaRecent", "1=1"), "all rows packed");
                helper.assertEquals(512, count(st, table, "1=1"), "events visible during backup");
            }
            database.updateCheckpoints(false);
            helper.assertEquals(64, checkpointPages(database), "compact checkpoint interval restored");
        } finally {
            database.shutdownDatabase();
        }
        database.initialiseDatabase();
        try {
            database.insertBatch(Collections.singletonList(new MigrationTestEvent()));
            try (Connection read = database.getReadOnlyConnection(); Statement st = read.createStatement()) {
                helper.assertEquals(1, count(st, table, "eventID=513"), "next id after restart");
                helper.assertEquals(1, count(st, table, "note=314"), "text affinity with a numeric SQL filter");
                helper.assertEquals(
                    511,
                    count(
                        st,
                        table,
                        "eventID=count+1 AND hex(note)='6265666F7265006166746572' AND x=" + Math.nextUp(0.1)),
                    "complete packed events");
            }
        } finally {
            database.shutdownDatabase();
        }
        helper.succeed();
    }

    private static int checkpointPages(LoggerDatabase database) throws SQLException {
        Connection writer = database.getDBConn();
        try (Statement st = writer.createStatement(); ResultSet rs = st.executeQuery("PRAGMA wal_autocheckpoint")) {
            if (!rs.next()) throw new SQLException("No auto-checkpoint threshold");
            return rs.getInt(1);
        }
    }

    @GameTest
    public static void compactLoggerReclaimsSpaceAfterPacking(GameTestHelper helper) throws Exception {
        String table = "TemporaTestReclaim" + UUID.randomUUID()
            .toString()
            .replace("-", "");
        helper.afterTest(() -> deleteDatabaseFiles(table));
        LoggerDatabase database = compactLogger(table).getDatabaseManager();
        database.genericConfig(throwawayConfig(helper));
        MigrationTestEvent event = new MigrationTestEvent();
        event.timestamp = System.currentTimeMillis();
        event.note = "kept";
        database.initialiseDatabase();
        try {
            database.insertBatch(Collections.nCopies(513, event));
            Connection conn = database.getDBConn();
            try (Statement st = conn.createStatement()) {
                // Mimic free pages left by packing a backlog without generating millions of events.
                st.execute("CREATE TABLE padding (data BLOB)");
                st.execute("INSERT INTO padding VALUES (zeroblob(1024 * 1024))");
                conn.commit();
                st.execute("DELETE FROM padding");
                conn.commit();
                prune(database);
                helper.assertEquals(1, count(st, "pragma_freelist_count", "freelist_count > 0"), "small gap kept");

                st.execute("INSERT INTO padding VALUES (zeroblob(17 * 1024 * 1024))");
                conn.commit();
                st.execute("DROP TABLE padding");
                conn.commit();
                try (Connection read = database.getReadOnlyConnection(); Statement snapshot = read.createStatement()) {
                    read.setAutoCommit(false);
                    helper.assertEquals(1, count(snapshot, "TemporaBlocksV1", "1=1"), "reader holds a snapshot");
                    prune(database);
                    helper.assertEquals(
                        1,
                        count(st, "pragma_freelist_count", "freelist_count > 0"),
                        "reader defers rebuild");
                    read.rollback();
                }
                prune(database);
                helper.assertEquals(1, count(st, "pragma_freelist_count", "freelist_count = 0"), "large gap reclaimed");
                helper.assertEquals(1, count(st, "TemporaBlocksV1", "1=1"), "packed events kept");
                helper.assertEquals(1, count(st, "TemporaRecent", "eventID=513"), "unpacked event kept");
            }
            database.insertBatch(Collections.singletonList(event));
        } finally {
            database.shutdownDatabase();
        }
        long bytes = DatabaseUtils.databaseDir()
            .resolve(table + ".db")
            .toFile()
            .length();
        helper.assertTrue(bytes > 0 && bytes < 1024 * 1024, "database file size after reclaim: " + bytes);
        database.initialiseDatabase();
        try (Connection read = database.getReadOnlyConnection(); Statement st = read.createStatement()) {
            helper.assertEquals(514, count(st, table, "note='kept' AND eventID BETWEEN 1 AND 514"), "events on reopen");
        } finally {
            database.shutdownDatabase();
        }
        helper.succeed();
    }

    // A db written by an older version of a logger opens without losing anything. Renamed columns keep their data, new
    // columns get their default, and a column that changed type (eventID was TEXT before it became the rowid) rebuilds
    // the table with fresh ids in time order. Events written after get ids too, which they didn't while eventID was
    // TEXT
    @GameTest
    public static void oldDatabaseIsMigratedWithoutLosingEvents(GameTestHelper helper) throws Exception {
        MigrationTestLogger logger = new MigrationTestLogger();
        deleteDatabaseFiles(logger.getLoggerName());
        helper.afterTest(() -> deleteDatabaseFiles(logger.getLoggerName()));

        // Out of time order on purpose, to check new ids follow time not insertion order
        try (Connection conn = DriverManager.getConnection(DatabaseUtils.jdbcUrl(logger.getLoggerName() + ".db"));
            Statement st = conn.createStatement()) {
            st.execute(
                "CREATE TABLE " + logger.getLoggerName()
                    + " (eventID TEXT PRIMARY KEY, timestamp INTEGER NOT NULL,"
                    + " dimensionID INTEGER NOT NULL, x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,"
                    + " note TEXT NOT NULL, oldCount INTEGER NOT NULL)");
            st.execute(
                "INSERT INTO " + logger.getLoggerName()
                    + " VALUES ('c4b1e0d2-0000-4000-8000-000000000003', 300, 0, 3, 64, 0, 'third', 30),"
                    + " ('c4b1e0d2-0000-4000-8000-000000000001', 100, 0, 1, 64, 0, 'first', 10),"
                    + " ('c4b1e0d2-0000-4000-8000-000000000002', 200, 0, 2, 64, 0, 'second', 20)");
        }

        LoggerDatabase database = logger.getDatabaseManager();
        database.genericConfig(throwawayConfig(helper));
        database.initialiseDatabase();
        try {
            MigrationTestEvent later = new MigrationTestEvent();
            later.timestamp = 400;
            later.note = "fourth";
            later.count = 40;
            database.insertBatch(Collections.singletonList(later));
        } finally {
            database.shutdownDatabase();
        }

        try (Connection conn = DriverManager.getConnection(DatabaseUtils.jdbcUrl(logger.getLoggerName() + ".db"));
            Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery(
                "SELECT type FROM pragma_table_info('" + logger.getLoggerName() + "') WHERE name = 'eventID'")) {
                helper.assertTrue(rs.next(), "eventID column is missing");
                helper.assertEquals("INTEGER", rs.getString(1), "eventID type after migrating");
            }

            List<String> rows = new ArrayList<>();
            try (ResultSet rs = st.executeQuery(
                "SELECT eventID, timestamp, note, count, addedLater FROM " + logger.getLoggerName()
                    + " ORDER BY eventID")) {
                while (rs.next()) {
                    rows.add(
                        rs.getLong(
                            1) + " " + rs.getLong(2) + " " + rs.getString(3) + " " + rs.getInt(4) + " " + rs.getInt(5));
                }
            }

            // Fresh ids in time order, renamed column kept, new column filled with its default, later event has its own
            // id
            List<String> expected = new ArrayList<>();
            expected.add("1 100 first 10 7");
            expected.add("2 200 second 20 7");
            expected.add("3 300 third 30 7");
            expected.add("4 400 fourth 40 7");
            helper.assertIterableEquals(
                expected,
                rows,
                "events after migrating (eventID timestamp note count addedLater)");
        }
        helper.succeed();
    }

    // Logger that only exists for the migration test. Never registered so it never logs anything by itself
    public static class MigrationTestLogger extends GenericPositionalLogger<MigrationTestEvent> {

        @Override
        public @NotNull String getLoggerName() {
            return "TemporaTestMigrationLogger";
        }

        @Override
        public @NotNull String getShortName() {
            return "test_migration";
        }

        @Override
        public @NotNull MigrationTestEvent newEventInfo() {
            return new MigrationTestEvent();
        }

        @Override
        public @NotNull LoggerEventType getLoggerEventType() {
            return LoggerEventType.None;
        }
    }

    // What a logger's event looks like after a few versions, one column renamed and one added since
    public static class MigrationTestEvent extends PositionalEventInfo {

        @Column
        public String note = "";

        @Column(renamedFrom = "oldCount")
        public int count;

        @Column
        public int addedLater = 7;

        @Override
        public String getLoggerName() {
            return "TemporaTestMigrationLogger";
        }
    }

    // Defaults

    // Every column is NOT NULL with its field's value in a new event as default, the annotation adds nothing else
    @GameTest
    public static void columnDefaultsComeFromJavaValues(GameTestHelper helper) {
        Map<String, String> conditions = new HashMap<>();
        for (ColumnDef col : ReflectionUtils.getAllTableColumns(new MigrationTestLogger())) {
            conditions.put(col.name, col.extraCondition);
        }
        helper.assertEquals("NOT NULL DEFAULT ''", conditions.get("note"), "note");
        helper.assertEquals("NOT NULL DEFAULT 7", conditions.get("addedLater"), "addedLater");
        helper.assertEquals("PRIMARY KEY", conditions.get("eventID"), "eventID, which SQLite fills in itself");
        helper.succeed();
    }

    // A logger with a column that starts null is refused, naming the field, so the author finds out straight away
    @GameTest
    public static void columnWithNullDefaultIsRefused(GameTestHelper helper) {
        IllegalStateException refused = helper.assertThrows(
            IllegalStateException.class,
            () -> ReflectionUtils.getAllTableColumns(new NullDefaultTestLogger()),
            "a column starting as null was accepted");
        helper.assertTrue(
            String.valueOf(refused.getMessage())
                .contains("NullDefaultTestEvent.owner"),
            "the refusal should name the field, got: " + refused.getMessage());
        helper.succeed();
    }

    public static class NullDefaultTestLogger extends GenericPositionalLogger<NullDefaultTestEvent> {

        @Override
        public @NotNull String getLoggerName() {
            return "TemporaTestNullDefaultLogger";
        }

        @Override
        public @NotNull String getShortName() {
            return "test_null_default";
        }

        @Override
        public @NotNull NullDefaultTestEvent newEventInfo() {
            return new NullDefaultTestEvent();
        }

        @Override
        public @NotNull LoggerEventType getLoggerEventType() {
            return LoggerEventType.None;
        }
    }

    public static class NullDefaultTestEvent extends PositionalEventInfo {

        @Column
        public String owner;

        @Override
        public String getLoggerName() {
            return "TemporaTestNullDefaultLogger";
        }
    }

    // A mod's broken entity can give a NaN rotation. SQLite binds NaN as NULL and every column is NOT NULL, so the
    // event has to be stored with 0 there, or it's lost
    @GameTest
    public static void notANumberIsStoredAsZero(GameTestHelper helper) throws Exception {
        NotANumberTestLogger logger = new NotANumberTestLogger();
        deleteDatabaseFiles(logger.getLoggerName());
        helper.afterTest(() -> deleteDatabaseFiles(logger.getLoggerName()));

        LoggerDatabase database = logger.getDatabaseManager();
        database.genericConfig(throwawayConfig(helper));
        database.initialiseDatabase();
        try {
            database.insertBatch(
                Arrays.asList(notANumberEvent("broken", Float.NaN, Double.NaN), notANumberEvent("fine", 1.5f, 2.5)));
        } finally {
            database.shutdownDatabase();
        }

        try (Connection conn = DriverManager.getConnection(DatabaseUtils.jdbcUrl(logger.getLoggerName() + ".db"));
            Statement st = conn.createStatement();
            ResultSet rs = st
                .executeQuery("SELECT note, yaw, amount FROM " + logger.getLoggerName() + " ORDER BY eventID")) {
            List<String> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(rs.getString(1) + " " + rs.getDouble(2) + " " + rs.getDouble(3));
            }
            helper.assertIterableEquals(Arrays.asList("broken 0.0 0.0", "fine 1.5 2.5"), rows, "rows stored");
        }
        helper.succeed();
    }

    private static NotANumberTestEvent notANumberEvent(String note, float yaw, double amount) {
        NotANumberTestEvent event = new NotANumberTestEvent();
        event.timestamp = System.currentTimeMillis();
        event.note = note;
        event.yaw = yaw;
        event.amount = amount;
        return event;
    }

    public static class NotANumberTestLogger extends GenericPositionalLogger<NotANumberTestEvent> {

        @Override
        public @NotNull String getLoggerName() {
            return "TemporaTestNotANumberLogger";
        }

        @Override
        public @NotNull String getShortName() {
            return "test_not_a_number";
        }

        @Override
        public @NotNull NotANumberTestEvent newEventInfo() {
            return new NotANumberTestEvent();
        }

        @Override
        public @NotNull LoggerEventType getLoggerEventType() {
            return LoggerEventType.None;
        }
    }

    public static class NotANumberTestEvent extends PositionalEventInfo {

        @Column
        public String note = "";

        @Column
        public float yaw;

        @Column
        public double amount;

        @Override
        public String getLoggerName() {
            return "TemporaTestNotANumberLogger";
        }
    }

    // One broken event

    // Migration test's events, from a logger whose chat line throws for a note of "boom"
    public static class BrokenEventTestLogger extends MigrationTestLogger {

        @Override
        public @NotNull String getLoggerName() {
            return "TemporaTestBrokenEventLogger";
        }

        @Override
        public @NotNull String getShortName() {
            return "test_broken_event";
        }

        @Override
        public @NotNull MigrationTestEvent newEventInfo() {
            return new BrokenTestEvent();
        }
    }

    public static class BrokenTestEvent extends MigrationTestEvent {

        @Override
        public String getLoggerName() {
            return "TemporaTestBrokenEventLogger";
        }
    }

    // Events SQLite refuses (here by a trigger, a real event has no easy way to fail a constraint) only cost themselves
    // however many of them lead the batch
    @GameTest
    public static void refusedEventsDropOnlyThemselves(GameTestHelper helper) throws Exception {
        RefusedEventTestLogger logger = new RefusedEventTestLogger();
        String table = logger.getLoggerName();
        deleteDatabaseFiles(table);
        helper.afterTest(() -> deleteDatabaseFiles(table));

        LoggerDatabase database = logger.getDatabaseManager();
        database.genericConfig(throwawayConfig(helper));
        database.initialiseDatabase();
        try {
            try (Connection conn = DriverManager.getConnection(DatabaseUtils.jdbcUrl(table + ".db"));
                Statement st = conn.createStatement()) {
                st.execute(
                    "CREATE TRIGGER refuse_event BEFORE INSERT ON " + table
                        + " WHEN NEW.x < 0 BEGIN SELECT RAISE(ABORT, 'refused'); END");
            }

            List<MigrationTestEvent> events = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                MigrationTestEvent event = new MigrationTestEvent();
                event.timestamp = i + 1;
                // First three get refused
                event.x = i < 3 ? -1 : i;
                event.note = "event " + i;
                events.add(event);
            }
            database.insertBatch(events);
        } finally {
            database.shutdownDatabase();
        }

        List<String> stored = new ArrayList<>();
        try (Connection conn = DriverManager.getConnection(DatabaseUtils.jdbcUrl(table + ".db"));
            Statement st = conn.createStatement();
            ResultSet rs = st.executeQuery("SELECT note FROM " + table + " ORDER BY timestamp")) {
            while (rs.next()) stored.add(rs.getString(1));
        }
        helper.assertIterableEquals(
            Arrays.asList("event 3", "event 4", "event 5", "event 6", "event 7"),
            stored,
            "events stored");
        helper.succeed();
    }

    public static class RefusedEventTestLogger extends MigrationTestLogger {

        @Override
        public @NotNull String getLoggerName() {
            return "TemporaTestRefusedEventLogger";
        }

        @Override
        public @NotNull String getShortName() {
            return "test_refused_event";
        }
    }

    // Pruning

    // Run the worker's maintenance pass on an unregistered test logger only.
    private static void prune(LoggerDatabase database) throws Exception {
        Method prune = LoggerDatabase.class.getDeclaredMethod("pruneOldData");
        prune.setAccessible(true);
        prune.invoke(database);
    }

    @GameTest
    public static void oldRetentionDefaultUpgradesOnce(GameTestHelper helper) {
        Configuration old = throwawayConfig(helper);
        String key = "oldestDataCutoff";
        old.get("original", key, "4months");
        old.get("custom", key, "120days");
        old.save();

        Configuration upgraded = Config.loadLoggerConfig(old.getConfigFile());
        helper.assertEquals("480days", upgraded.getString(key, "original", "", ""), "old default upgraded");
        helper.assertEquals("120days", upgraded.getString(key, "custom", "", ""), "explicit duration kept");
        upgraded.get("original", key, "")
            .set("4months");
        upgraded.save();

        Configuration reloaded = Config.loadLoggerConfig(old.getConfigFile());
        helper.assertEquals("4months", reloaded.getString(key, "original", "", ""), "later user edit kept");
        helper.succeed();
    }

    @GameTest
    public static void defaultRetentionAppliesToPackedAndRecentEvents(GameTestHelper helper) throws Exception {
        String table = "TemporaTestRetention";
        deleteDatabaseFiles(table);
        helper.afterTest(() -> deleteDatabaseFiles(table));
        LoggerDatabase database = compactLogger(table).getDatabaseManager();
        database.genericConfig(throwawayConfig(helper));
        database.initialiseDatabase();
        try {
            helper.assertEquals(TimeUnit.DAYS.toMillis(480), database.getOldestDataMilliseconds(), "retention");
            long now = System.currentTimeMillis();
            List<MigrationTestEvent> events = new ArrayList<>();
            // One packed block and two recent rows, each containing both ages.
            for (int i = 0; i < 514; i++) {
                MigrationTestEvent event = new MigrationTestEvent();
                event.timestamp = now - TimeUnit.DAYS.toMillis(i % 2 == 0 ? 479 : 481);
                events.add(event);
            }
            database.insertBatch(events);
            try (Statement st = database.getDBConn()
                .createStatement()) {
                helper.assertEquals(1, count(st, "TemporaBlocksV1", "1=1"), "packed block");
                prune(database);
                helper.assertEquals(257, count(st, table, "eventID % 2 = 1"), "479-day-old events kept");
                helper.assertEquals(0, count(st, table, "eventID % 2 = 0"), "481-day-old events pruned");
            }
        } finally {
            database.shutdownDatabase();
        }
        helper.succeed();
    }

    // Events older than the logger's oldestDataCutoff get deleted, newer ones kept
    @GameTest(timeoutTicks = 300)
    public static void oldEventsArePruned(GameTestHelper helper) {
        GenericPositionalLogger<PlayerBlockBreakEventInfo> logger = TemporaEvents.playerBlockBreakLogger;
        TestPos pos = helper.absolute(TestPos.at(2, 1, 2));
        Probe<List<PositionalEventInfo>> before = new Probe<>(helper, "oldEventsArePruned.before");
        Probe<List<PositionalEventInfo>> after = new Probe<>(helper, "oldEventsArePruned.after");

        helper.startSequence()
            .thenExecute("log a break from 1970, older than any cutoff, and one from now", () -> {
                logger.queueEventInfo(breakEvent(helper, pos, 1));
                logger.queueEventInfo(breakEvent(helper, pos, System.currentTimeMillis()));
            })
            .thenWaitUntil(
                "both are stored",
                100,
                () -> assertCount(helper, before.poll(() -> eventsNear(helper, logger, pos, 0)), 2))
            .thenExecute("prune", logger::requestPrune)
            .thenWaitUntil("only the new one is left", 200, () -> {
                List<PositionalEventInfo> left = after.poll(() -> eventsNear(helper, logger, pos, 0));
                assertCount(helper, left, 1);
                helper.assertTrue(left.get(0).timestamp > 1, "the old event was kept and the new one deleted");
            })
            .thenSucceed();
    }

    // Players

    // Player columns store the player's number from Players.db not their UUID, the same number however the UUID is
    // written, and read back as the UUID. Events with no player store the unknown player's 0
    @GameTest
    public static void playerColumnsStoreNumbers(GameTestHelper helper) throws Exception {
        PlayerTestLogger logger = new PlayerTestLogger();
        String table = logger.getLoggerName();
        deleteDatabaseFiles(table);
        helper.afterTest(() -> deleteDatabaseFiles(table));
        String uuid = UUID.randomUUID()
            .toString();

        LoggerDatabase database = logger.getDatabaseManager();
        database.genericConfig(throwawayConfig(helper));
        database.initialiseDatabase();
        try {
            List<PlayerTestEvent> events = new ArrayList<>();
            for (String player : new String[] { uuid, uuid.toUpperCase(Locale.ROOT),
                PlayerUtils.UNKNOWN_PLAYER_NAME }) {
                PlayerTestEvent event = new PlayerTestEvent();
                event.timestamp = events.size() + 1;
                event.playerUUID = player;
                events.add(event);
            }
            database.insertBatch(events);
        } finally {
            database.shutdownDatabase();
        }

        int id = PlayerIDs.lookupID(uuid);
        helper.assertTrue(id > PlayerIDs.UNKNOWN_ID, "the player should have a number of their own, got " + id);
        helper.assertEquals(id, PlayerIDs.idFor(uuid), "the number other loggers store for them");

        try (Connection conn = DriverManager.getConnection(DatabaseUtils.jdbcUrl(table + ".db"));
            Statement st = conn.createStatement()) {
            try (ResultSet rs = st
                .executeQuery("SELECT type FROM pragma_table_info('" + table + "') WHERE name = 'playerUUID'")) {
                helper.assertTrue(rs.next(), "playerUUID column is missing");
                helper.assertEquals("INTEGER", rs.getString(1), "playerUUID column type");
            }

            List<String> stored = new ArrayList<>();
            try (ResultSet rs = st
                .executeQuery("SELECT typeof(playerUUID), playerUUID FROM " + table + " ORDER BY timestamp")) {
                while (rs.next()) stored.add(rs.getString(1) + " " + rs.getLong(2));
            }
            helper.assertIterableEquals(
                Arrays.asList("integer " + id, "integer " + id, "integer " + PlayerIDs.UNKNOWN_ID),
                stored,
                "stored players (type number)");

            List<String> readBack = new ArrayList<>();
            try (ResultSet rs = st.executeQuery("SELECT * FROM " + table + " ORDER BY timestamp")) {
                for (PlayerTestEvent event : logger.generateQueryResults(rs)) readBack.add(event.playerUUID);
            }
            helper.assertIterableEquals(
                Arrays.asList(uuid, uuid, PlayerUtils.UNKNOWN_PLAYER_NAME),
                readBack,
                "players read back as events");
        }

        // Players.db explains the number for anyone reading the dbs outside the game
        try (Connection conn = DriverManager.getConnection(DatabaseUtils.jdbcUrl(PlayerIDs.TABLE + ".db"));
            PreparedStatement ps = conn.prepareStatement("SELECT uuid FROM " + PlayerIDs.TABLE + " WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                helper.assertTrue(rs.next(), "Players.db has no row for number " + id);
                helper.assertEquals(uuid, rs.getString(1), "UUID stored in Players.db");
            }
        }

        Map<String, String> conditions = new HashMap<>();
        for (ColumnDef col : ReflectionUtils.getAllTableColumns(logger)) {
            conditions.put(col.name, col.extraCondition);
        }
        helper.assertEquals("NOT NULL DEFAULT 0", conditions.get("playerUUID"), "playerUUID, the unknown player");
        helper.succeed();
    }

    // /tempora sql matches players with player('<name or UUID>'), the number they're stored as
    @GameTest
    public static void sqlPlayerFunctionGivesNumber(GameTestHelper helper) throws Exception {
        String uuid = UUID.randomUUID()
            .toString();
        int id = PlayerIDs.idFor(uuid);

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite::memory:");
            Statement st = conn.createStatement()) {
            PlayerIDs.addSqlFunction(conn);

            try (ResultSet rs = st.executeQuery("SELECT player('" + uuid.toUpperCase(Locale.ROOT) + "')")) {
                helper.assertTrue(rs.next(), "player() returned no row");
                helper.assertEquals(id, rs.getInt(1), "player() of a stored player");
            }

            String error = null;
            try (ResultSet rs = st.executeQuery("SELECT player('no_such_player_ever')")) {
                rs.next();
            } catch (SQLException e) {
                error = e.getMessage();
            }
            helper.assertTrue(
                error != null && error.contains("no_such_player_ever"),
                "player() of someone who never joined should be an error naming them, got " + error);
        }
        helper.succeed();
    }

    // A logger whose p: column isn't a PLAYER column could never match a player, so it's refused
    @GameTest
    public static void textPlayerColumnIsRefused(GameTestHelper helper) {
        IllegalStateException refused = helper.assertThrows(
            IllegalStateException.class,
            () -> new TextPlayerColumnTestLogger().checkColumns(),
            "a TEXT player column was accepted");
        helper.assertTrue(
            String.valueOf(refused.getMessage())
                .contains("note"),
            "the refusal should name the column, got: " + refused.getMessage());
        helper.succeed();
    }

    // f: columns come from nameRole on the fields, a group per thing with its columns in part order
    @GameTest
    public static void nameRolesGroupUp(GameTestHelper helper) {
        GenericLogger<?> logger = new CheckedTestLogger<>("TemporaTestNameRoles", NameRolesEvent::new);
        logger.checkColumns();

        Map<String, List<String>> groups = new HashMap<>();
        for (NameColumns.Group group : logger.nameColumns()
            .groups()) {
            groups.put(
                group.role.getClass()
                    .getSimpleName() + "/" + group.name,
                group.columns);
        }
        helper.assertEquals(5, groups.size(), "groups");
        helper.assertEquals(Arrays.asList("firstID", "firstMeta"), groups.get("ItemNames/first"), "first item");
        helper.assertEquals(Arrays.asList("secondID", "secondMeta"), groups.get("ItemNames/second"), "second item");
        helper.assertEquals(Collections.singletonList("mob"), groups.get("MobNames/"), "mob");
        helper.assertEquals(Collections.singletonList("killer"), groups.get("MobNames/killer"), "second mob");
        helper.assertEquals(Collections.singletonList("got"), groups.get("AchievementNames/"), "achievement");
        helper.succeed();
    }

    // Other mods add their own roles with any number of parts, and those work like the built in ones
    @GameTest
    public static void modRolesWorkLikeBuiltIn(GameTestHelper helper) throws Exception {
        GenericLogger<?> logger = new CheckedTestLogger<>("TemporaTestModRole", MachineEvent::new);
        logger.checkColumns();
        helper.assertEquals(
            Arrays.asList("machineBlock", "machineMeta", "machineTier", "machineMode"),
            logger.nameColumns()
                .indexColumns(),
            "columns in part order");

        ResolvedNames.Builder builder = new ResolvedNames.Builder();
        builder.add(TestMachineNames.class, 5, NamePart.ANY, 2, "fast");
        // Covered by the one above, so it doesn't count
        builder.add(TestMachineNames.class, 5, 3, 2, "fast");
        builder.add(TestMachineNames.class, 6, 1, 1, "slow");
        ResolvedNames resolved = builder.build();
        helper.assertEquals(
            2,
            resolved.matches(TestMachineNames.class)
                .size(),
            "machines matched");

        String condition = logger.textFilterCondition(TextFilter.of("test", resolved));
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite::memory:");
            Statement st = conn.createStatement()) {
            st.execute(
                "CREATE TABLE machines (machineBlock INTEGER, machineMeta INTEGER, machineTier INTEGER,"
                    + " machineMode TEXT)");
            st.execute(
                "INSERT INTO machines VALUES (5, 0, 2, 'fast'), (5, 9, 2, 'fast'), (5, 0, 3, 'fast'),"
                    + " (6, 1, 1, 'slow'), (6, 1, 1, 'fast')");
            helper.assertEquals(3, count(st, "machines", condition), "machines matched in SQL");
        }
        helper.succeed();
    }

    // f: puts these columns into SQL as numbers or text, and a thing needs all its parts, so anything else is refused
    // on register instead of breaking the first f: lookup
    @GameTest
    public static void missingPartIsRefused(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestMissingPart", MissingPartEvent::new));
    }

    @GameTest
    public static void textItemIDIsRefused(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestTextItemID", TextItemIDEvent::new));
    }

    @GameTest
    public static void numberEntityNameIsRefused(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestNumberMob", NumberEntityNameEvent::new));
    }

    @GameTest
    public static void numberAchievementIsRefused(GameTestHelper helper) {
        assertRefusedAtRegister(
            helper,
            new CheckedTestLogger<>("TemporaTestNumberAchievement", NumberAchievementEvent::new));
    }

    @GameTest
    public static void unknownPartIsRefused(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestUnknownPart", UnknownPartEvent::new));
    }

    @GameTest
    public static void unnamedPartIsRefused(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestUnnamedPart", UnnamedPartEvent::new));
    }

    @GameTest
    public static void samePartTwiceIsRefused(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestSamePartTwice", SamePartTwiceEvent::new));
    }

    @GameTest
    public static void roleWithoutConstructorIsRefused(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestBadRole", BadRoleEvent::new));
    }

    // What textFilterCondition gives has to pick the right rows in SQLite, both the default from nameRole columns and
    // TextFilter.condition on columns a logger picks itself (here items in a table of their own)
    @GameTest
    public static void nameConditionsMatchInSql(GameTestHelper helper) throws Exception {
        ResolvedNames.Builder builder = new ResolvedNames.Builder();
        builder.item(35, 14);
        builder.item(1, ResolvedNames.ANY_META);
        builder.entity("O'Brien");
        TextFilter names = TextFilter.of("test", builder.build());

        ResolvedNames.Builder mobsOnly = new ResolvedNames.Builder();
        mobsOnly.entity("Zombie");

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite::memory:");
            Statement st = conn.createStatement()) {
            st.execute(
                "CREATE TABLE changes (beforePickBlockID INTEGER, beforePickBlockMeta INTEGER,"
                    + " afterPickBlockID INTEGER, afterPickBlockMeta INTEGER)");
            // Red wool before, stone of any meta after, then two that match neither
            st.execute("INSERT INTO changes VALUES (35, 14, 0, 0), (0, 0, 1, 5), (35, 0, 0, 0), (2, 0, 3, 0)");
            String byDefault = TemporaEvents.blockChangeLogger.textFilterCondition(names);
            helper.assertEquals(2, count(st, "changes", byDefault), "block changes matched before or after");
            helper.assertTrue(
                TemporaEvents.blockChangeLogger.textFilterCondition(TextFilter.of("test", mobsOnly.build())) == null,
                "a mob only filter should skip block changes");

            st.execute("CREATE TABLE events (eventID INTEGER)");
            st.execute("CREATE TABLE drops (eventID INTEGER, id INTEGER, meta INTEGER)");
            st.execute("INSERT INTO events VALUES (1), (2), (3)");
            st.execute("INSERT INTO drops VALUES (1, 35, 14), (2, 35, 1), (3, 1, 9)");
            String custom = "EXISTS (SELECT 1 FROM drops WHERE drops.eventID = events.eventID AND "
                + names.condition(ItemNames.class, "drops.id", "drops.meta")
                + ")";
            helper.assertEquals(2, count(st, "events", custom), "events with a matching drop");

            st.execute("CREATE TABLE mobs (name TEXT)");
            st.execute("INSERT INTO mobs VALUES ('O''Brien'), ('Zombie')");
            helper.assertEquals(1, count(st, "mobs", names.condition(MobNames.class, "name")), "mobs matched by name");
        }
        helper.succeed();
    }

    private static int count(Statement st, String table, String condition) throws SQLException {
        try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table + " WHERE " + condition)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    public static class NameRolesEvent extends CheckedTestEvent {

        @Column(nameRole = ItemNames.class, part = ItemNames.ID, group = "first")
        public int firstID;

        @Column(nameRole = ItemNames.class, part = ItemNames.META, group = "first")
        public int firstMeta;

        @Column(nameRole = ItemNames.class, part = ItemNames.ID, group = "second")
        public int secondID;

        @Column(nameRole = ItemNames.class, part = ItemNames.META, group = "second")
        public int secondMeta;

        @Column(nameRole = MobNames.class)
        public String mob = "";

        @Column(nameRole = MobNames.class, group = "killer")
        public String killer = "";

        @Column(nameRole = AchievementNames.class)
        public String got = "";
    }

    // A role like another mod would add, with four parts
    public static final class TestMachineNames implements NameRole {

        public static final String BLOCK = "block";
        public static final String META = "meta";
        public static final String TIER = "tier";
        public static final String MODE = "mode";

        @Override
        public List<NamePart> parts() {
            return Arrays
                .asList(NamePart.integer(BLOCK), NamePart.integer(META), NamePart.integer(TIER), NamePart.text(MODE));
        }

    }

    public static class MachineEvent extends CheckedTestEvent {

        // Out of part order on purpose, the group puts them back in order
        @Column(nameRole = TestMachineNames.class, part = TestMachineNames.MODE)
        public String machineMode = "";

        @Column(nameRole = TestMachineNames.class, part = TestMachineNames.BLOCK)
        public int machineBlock;

        @Column(nameRole = TestMachineNames.class, part = TestMachineNames.TIER)
        public int machineTier;

        @Column(nameRole = TestMachineNames.class, part = TestMachineNames.META)
        public int machineMeta;
    }

    public static class MissingPartEvent extends CheckedTestEvent {

        @Column(nameRole = ItemNames.class, part = ItemNames.ID)
        public int itemID;
    }

    public static class TextItemIDEvent extends CheckedTestEvent {

        @Column(nameRole = ItemNames.class, part = ItemNames.ID)
        public String itemID = "";

        @Column(nameRole = ItemNames.class, part = ItemNames.META)
        public int itemMeta;
    }

    public static class NumberEntityNameEvent extends CheckedTestEvent {

        @Column(nameRole = MobNames.class)
        public int mob;
    }

    public static class NumberAchievementEvent extends CheckedTestEvent {

        @Column(nameRole = AchievementNames.class)
        public int achievement;
    }

    public static class UnknownPartEvent extends CheckedTestEvent {

        @Column(nameRole = MobNames.class, part = "colour")
        public String mob = "";
    }

    // Items have two parts, so a column has to say which
    public static class UnnamedPartEvent extends CheckedTestEvent {

        @Column(nameRole = ItemNames.class)
        public int itemID;
    }

    public static class SamePartTwiceEvent extends CheckedTestEvent {

        @Column(nameRole = MobNames.class)
        public String mob = "";

        @Column(nameRole = MobNames.class)
        public String otherMob = "";
    }

    public static final class NoConstructorNames implements NameRole {

        public NoConstructorNames(String unused) {}

        @Override
        public List<NamePart> parts() {
            return Collections.singletonList(NamePart.text("name"));
        }

    }

    public static class BadRoleEvent extends CheckedTestEvent {

        @Column(nameRole = NoConstructorNames.class)
        public String thing = "";
    }

    public static class PlayerTestLogger extends GenericPositionalLogger<PlayerTestEvent> {

        @Override
        protected String playerColumn() {
            return "playerUUID";
        }

        @Override
        public @NotNull String getLoggerName() {
            return "TemporaTestPlayerLogger";
        }

        @Override
        public @NotNull String getShortName() {
            return "test_player";
        }

        @Override
        public @NotNull PlayerTestEvent newEventInfo() {
            return new PlayerTestEvent();
        }

        @Override
        public @NotNull LoggerEventType getLoggerEventType() {
            return LoggerEventType.None;
        }
    }

    public static class PlayerTestEvent extends PositionalEventInfo {

        @Column(type = ColumnType.PLAYER)
        public String playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;

        @Override
        public String getLoggerName() {
            return "TemporaTestPlayerLogger";
        }
    }

    // Migration test's logger with its TEXT note column as the player column
    public static class TextPlayerColumnTestLogger extends MigrationTestLogger {

        @Override
        protected String playerColumn() {
            return "note";
        }
    }

    // Register time checks

    // Every logger's columns get checked on register, not just ones with a player column, so a column Tempora can't
    // store fails there not on server start
    @GameTest
    public static void validGlobalLoggerPassesRegisterCheck(GameTestHelper helper) {
        new CheckedTestLogger<>("TemporaTestValidGlobal", ValidColumnEvent::new).checkColumns();
        helper.succeed();
    }

    @GameTest
    public static void unknownFieldTypeIsRefusedAtRegister(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestCharColumn", CharColumnEvent::new));
    }

    @GameTest
    public static void sqlKeywordColumnIsRefusedAtRegister(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestKeywordColumn", KeywordColumnEvent::new));
    }

    // SQLite column names ignore case, so this is a second timestamp column
    @GameTest
    public static void columnClashingWithBaseColumnIsRefusedAtRegister(GameTestHelper helper) {
        assertRefusedAtRegister(helper, new CheckedTestLogger<>("TemporaTestClashColumn", ClashColumnEvent::new));
    }

    private static void assertRefusedAtRegister(GameTestHelper helper, GenericLogger<?> logger) {
        helper.assertThrows(
            IllegalStateException.class,
            logger::checkColumns,
            logger.getLoggerName() + "'s columns were accepted");
        helper.succeed();
    }

    // Global logger with no player column, only exists to have its columns checked. Never registered
    public static class CheckedTestLogger<E extends GlobalEventInfo> extends GenericGlobalLogger<E> {

        private final String name;
        private final Supplier<E> events;

        CheckedTestLogger(String name, Supplier<E> events) {
            this.name = name;
            this.events = events;
        }

        @Override
        public @NotNull String getLoggerName() {
            return name;
        }

        @Override
        public @NotNull String getShortName() {
            return "test_checked";
        }

        @Override
        public @NotNull E newEventInfo() {
            return events.get();
        }

        @Override
        public @NotNull LoggerEventType getLoggerEventType() {
            return LoggerEventType.None;
        }
    }

    public abstract static class CheckedTestEvent extends GlobalEventInfo {

        @Override
        public String getLoggerName() {
            return "TemporaTestChecked";
        }
    }

    public static class ValidColumnEvent extends CheckedTestEvent {

        @Column
        public String note = "";
    }

    public static class CharColumnEvent extends CheckedTestEvent {

        @Column
        public char letter = 'a';
    }

    public static class KeywordColumnEvent extends CheckedTestEvent {

        @Column
        public int order;
    }

    public static class ClashColumnEvent extends CheckedTestEvent {

        @Column
        public long Timestamp;
    }

    // Mobs

    // Mob positions store each mob's UUID and name once in the Mobs table and events read back with them. A mob whose
    // events have all aged out gets pruned from Mobs, and stored again under a new number if it turns up later
    @GameTest
    public static void mobPositionsStoreEachMobOnce(GameTestHelper helper) throws Exception {
        MobTestLogger logger = new MobTestLogger();
        deleteDatabaseFiles(MobTestLogger.NAME);
        helper.afterTest(() -> deleteDatabaseFiles(MobTestLogger.NAME));
        String zombie = UUID.randomUUID()
            .toString();
        String cow = UUID.randomUUID()
            .toString();
        long now = System.currentTimeMillis();

        LoggerDatabase database = logger.getDatabaseManager();
        database.genericConfig(throwawayConfig(helper));
        database.initialiseDatabase();
        try {
            Connection conn = database.getDBConn();

            // Cow was last seen long before the oldest kept events, so pruning will delete it
            database.insertBatch(
                Arrays.asList(
                    mobEvent(zombie, "Zombie", now),
                    mobEvent(zombie, "Zombie", now + 1),
                    mobEvent(cow, "Cow", 1)));
            helper.assertIterableEquals(
                Arrays.asList(zombie + " Zombie", cow + " Cow"),
                mobsStored(conn),
                "mobs stored once each (uuid name)");

            List<EntityPositionEventInfo> events = readMobEvents(logger, conn);
            List<String> readBack = new ArrayList<>();
            for (EntityPositionEventInfo event : events) readBack.add(event.entityUUID + " " + event.entityName);
            helper.assertIterableEquals(
                Arrays.asList(cow + " Cow", zombie + " Zombie", zombie + " Zombie"),
                readBack,
                "events read back (uuid name), oldest first");
            helper.assertEquals(events.get(1).mobID, events.get(2).mobID, "the zombie's two events share a number");
            long cowNumber = events.get(0).mobID;

            // An hour later lastSeen gets updated
            database.insertBatch(Collections.singletonList(mobEvent(zombie, "Zombie", now + 3_600_001)));
            try (Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT lastSeen FROM Mobs WHERE uuid = '" + zombie + "'")) {
                helper.assertTrue(rs.next(), "the zombie is missing from Mobs");
                helper.assertEquals(now + 3_600_001, rs.getLong(1), "the zombie's lastSeen");
            }

            logger.pruneMobs(conn);
            conn.commit();
            helper.assertIterableEquals(
                Collections.singletonList(zombie + " Zombie"),
                mobsStored(conn),
                "mobs left after pruning");

            // Cow turns up again and gets stored again, even though the logger still has it cached
            database.insertBatch(Collections.singletonList(mobEvent(cow, "Cow", now)));
            helper.assertIterableEquals(
                Arrays.asList(zombie + " Zombie", cow + " Cow"),
                mobsStored(conn),
                "mobs once the cow is back");
            List<EntityPositionEventInfo> after = readMobEvents(logger, conn);
            // Last stored. Not the newest by time, the zombie's event an hour on is later
            EntityPositionEventInfo newest = Collections.max(after, Comparator.comparingLong(event -> event.eventID));
            helper.assertEquals(cow, newest.entityUUID, "the cow's new event reads back as the cow");
            helper.assertTrue(newest.mobID != cowNumber, "the cow should have a new number, got " + newest.mobID);
        } finally {
            database.shutdownDatabase();
        }
        helper.succeed();
    }

    private static EntityPositionEventInfo mobEvent(String uuid, String name, long timestamp) {
        EntityPositionEventInfo event = new EntityPositionEventInfo();
        event.timestamp = timestamp;
        event.entityUUID = uuid;
        event.entityName = name;
        return event;
    }

    private static List<String> mobsStored(Connection conn) throws SQLException {
        List<String> mobs = new ArrayList<>();
        try (Statement st = conn.createStatement();
            ResultSet rs = st.executeQuery("SELECT uuid, name FROM Mobs ORDER BY id")) {
            while (rs.next()) mobs.add(rs.getString(1) + " " + rs.getString(2));
        }
        return mobs;
    }

    // Oldest first with UUIDs and names filled in from Mobs, like a lookup does
    private static List<EntityPositionEventInfo> readMobEvents(MobTestLogger logger, Connection conn)
        throws SQLException {
        List<EntityPositionEventInfo> events;
        try (Statement st = conn.createStatement();
            ResultSet rs = st.executeQuery("SELECT * FROM " + MobTestLogger.NAME + " ORDER BY timestamp, eventID")) {
            events = logger.generateQueryResults(rs);
        }
        logger.loadExtras(events, conn);
        return events;
    }

    // Mob position logger with its own db. Never registered
    public static class MobTestLogger extends EntityPositionLogger {

        static final String NAME = "TemporaTestMobLogger";

        @Override
        public @NotNull String getLoggerName() {
            return NAME;
        }

        @Override
        public @NotNull String getShortName() {
            return "test_mob";
        }

        void pruneMobs(Connection conn) throws SQLException {
            pruneExtras(conn);
        }
    }

    // Helpers

    private static PlayerBlockBreakEventInfo breakEvent(GameTestHelper helper, TestPos pos, long timestamp) {
        PlayerBlockBreakEventInfo event = new PlayerBlockBreakEventInfo();
        event.timestamp = timestamp;
        event.dimensionID = helper.getWorld().provider.dimensionId;
        event.x = pos.x();
        event.y = pos.y();
        event.z = pos.z();
        event.blockID = Block.getIdFromBlock(Blocks.stone);
        event.pickBlockID = event.blockID;
        event.playerUUID = PlayerUtils.UNKNOWN_PLAYER_NAME;
        event.encodedNBT = "";
        return event;
    }

    // Config for a logger the test makes, defaults only and never saved. Forge creates the file empty so it gets
    // deleted once the test ends
    private static Configuration throwawayConfig(GameTestHelper helper) {
        File file = DatabaseUtils.databaseDir()
            .resolve("tempora_test_" + helper.getOriginX() + "_" + helper.getOriginZ() + ".cfg")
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
