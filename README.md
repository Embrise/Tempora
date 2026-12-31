# Tempora — Embrise server-side audit fork

This fork of [GTNH Tempora](https://github.com/GTNewHorizons/Tempora) records server events in SQLite for external investigation. Install the jar **only on the server**; players use an ordinary matching GTNH client without Tempora.

## 1.0.5-Embrise

This fork tracks its own release numbers. It started from GTNH Tempora 1.0.3 and includes selected fixes through [upstream 1.1.3](https://github.com/GTNewHorizons/Tempora/tree/1.1.3). The mod ID, configuration paths and SQLite formats are unchanged.

- Forge item-use handlers ignore fake players, including OpenComputers inventory permission checks. Explicit calls to `TemporaApi.logItemUse` still work.
- The optional TPS logger counts ticks per elapsed second so freezes affect the reported rate. The optional block-change logger skips Java reflection frames when grouping stack traces.
- During `/save-off`, SQLite writers keep recording events in their write-ahead logs (WAL). See the backup notes below.
- The six compact loggers now [reclaim unused disk space](#reclaiming-space-after-an-upgrade) after packing and pruning. Reclamation waits while world saving is paused.

## Collection defaults

The 17 collectors keep their SQL query names, player-ID mapping, background writes, retention and saved region rules. New configs enable only the ten player behavior/item-flow collectors: achievements, commands, inventory transfers, pickups/drops, item use, player block breaks/placements, connections, deaths and positions. Mob position/spawn/death, explosions, generic block changes, TPS and weather default to disabled. Existing configs retain their explicit enabled values; set these seven categories to `B:enabled=false` when upgrading to this profile. Client rendering, history ghosts, custom chat/click actions, packets, wand, custom blocks, and all `/tempora` commands are removed. Failures and dropped-event warnings go to the server log.

This phase does **not** add NEI/creative item-generation auditing, automatic cheat detection, or complete item provenance. Existing command records cover player-issued command events, not proof that a command succeeded or every admin action. Container logging is not an audit of all inventory mutations.

## Installation and configuration

1. Stop the test server, back up its world and `config/tempora`, then replace the old Tempora jar in `mods` with the built runtime jar (not `-dev` or `-sources`). Remove Tempora from the test client.
2. Set `B:enabled=true` in the `general` section of `config/tempora/tempora.cfg` and restart. The shipped default remains off outside development/CI.
3. Set retention per logger in `positional_loggers.cfg` and `global_loggers.cfg`. The default is **480 days** (`S:oldestDataCutoff=480days`). Existing `client.cfg` and `commands.cfg` are ignored.
4. Existing `<world>/tempora/regions.dat` rules are still loaded. There is no in-game region editor. Preserve this file when migrating; no rules means each logger uses its own `logByDefault` setting.

On first load, Tempora updates the old `4months` value in unversioned logger files to `480days`. Other durations are preserved. To keep the old 120-day limit, set `120days` before upgrading. Later edits, including `4months`, persist across restarts. Extending retention cannot restore deleted events.

Old wand/rendering/debug blocks are no longer registered. Back up worlds containing them before migration. The game may report missing registry entries. Do not approve unrelated missing entries automatically.

## Database access

Files are under `<world>/tempora/databases/`, one `.db` per logger plus `Players.db`. A column called `playerUUID` actually stores a numeric ID referencing `Players(id, uuid)`; join that table to recover the UUID. Item IDs are numeric IDs from that world/pack. Preserve the world's registry mapping when interpreting historic records.

Open SQLite with a read-only connection. SQL queries may briefly lag because writes are queued.

### Backups

When the overworld stops saving, each writer, including `Players.db`, pauses automatic checkpoints and tries to flush existing WAL data without waiting for readers. Pruning waits until saving resumes. Each connection restores its original checkpoint interval, including 64 pages for compact logs. A WAL reaching 2 GiB re-enables checkpoints for that database even if saving is still off.

Workers switch asynchronously. This reduces changes to the main files during backups but cannot guarantee a single snapshot across all databases. A live `.db` file alone can omit recent events. Use SQLite's backup API for an individual live database. For a consistent set, stop the server and back up the world and configuration together.

### Example query

Open `ItemPickupDropLogger.db`, then attach `Players.db` from the same directory. Adjust the path for your SQL client.

```sql
ATTACH DATABASE 'Players.db' AS player_map;
SELECT e.eventID,
       datetime(e.timestamp / 1000, 'unixepoch') AS time_utc,
       p.uuid, e.action, e.itemID, e.itemMetadata, e.amount,
       e.dimensionID, e.x, e.y, e.z, e.encodedNBT
FROM ItemPickupDropLogger AS e
LEFT JOIN player_map.Players AS p ON p.id = e.playerUUID
ORDER BY e.eventID DESC LIMIT 100;
```

Use the action constants in `ItemPickupDropLogger.Action` to interpret `action`. NBT is encoded using the existing `NBTUtils` format; it is not plain JSON. Logger failures, queue saturation and dropped events are reported in `logs/latest.log` under `tempora`.

### Compressed player logs

The mod commits incoming events to an indexed SQLite table. Its background writer packs groups of up to 512 events into independent zlib blocks for inventory transfers, pickups/drops, item use, block breaks, block placements and player positions. Moving rows into a block is atomic. Recent events and exceptionally large values remain available in the write table. The public view reads both forms. Event IDs, millisecond timestamps, binary64 coordinates, binary NBT and text markers are preserved. Historical player and position searches may scan blocks and take longer.

Use the included Python 3 reader with SQLite JSON support. It registers the SQLite functions required by the views and attaches the adjacent player map. From this repository, for example:

```sh
python tools/query_logs.py World/tempora/databases/ItemPickupDropLogger.db "SELECT eventID, timestamp, itemID, amount FROM ItemPickupDropLogger WHERE playerUUID=1 ORDER BY eventID DESC LIMIT 20"
```

SQLite clients with `sqlar_uncompress`, `ieee754_from_blob`, `unhex` and JSON support can query the views directly. To use a client without these functions, or to return a compact logger to the old mod, export that database to a new file:

```sh
python tools/query_logs.py World/tempora/databases/InventoryLogger.db --export InventoryLogger.db
```

Export rebuilds ordinary rows and indexes and checks database integrity. Keep `Players.db` alongside exported event files. Allow space for the expanded copy.

### Reclaiming space after an upgrade

Stop the server and keep a full backup before upgrading. The six compact loggers pack existing rows in the background. Their normal retention settings still apply. When packing and pruning have caught up and the write queue is empty, the worker checks for unused space. It runs SQLite `VACUUM` when at least 16 MiB and 25% of the database are free. Smaller gaps are reused for new records.

Only one database rebuilds at a time. Allow [up to twice the size of that database](https://www.sqlite.org/lang_vacuum.html) in free disk space. A busy reader, insufficient space or a pause in world saving can defer work until the next maintenance pass (normally ten minutes). Look for `Reclaimed ... bytes` in the server log. Avoid copying live database files during migration. A pause in world saving does not guarantee a consistent SQLite snapshot. Existing backup archives stay unchanged.

## Build and regression tests

Release tags end in `-Embrise`, for example `1.0.5-Embrise`. GTNHGradle uses the tag for the jar filename and the version reported by Forge. To build a candidate before tagging, set the `VERSION` environment variable for that build.

Use the checked-in Gradle wrapper: `gradlew.bat build`. The full runtime jar is in `build/libs`. `build` compiles the game tests but does not execute them. Collection/database game tests require Horizon-QA and a running Minecraft server. The repository's `runFullPackServerTests` task uses a **daily pack** by default; for GTNH 2.9.0 stable, use an already installed stable test server, the Horizon-QA release jar, and a separate test world with `-Dhorizonqa.mode=ci -Dhorizonqa.tests=tempora`.

The game-test database reads run off the server thread and own/close their read-only connections. Removed command, rendering and packet tests are retired; collection, database migration/pruning, region, world generation, inventory and pickup/drop tests remain.

## Compatibility and rollback

Keep all logger databases and `Players.db` together. Compact logs require the reader functions described above. Older mod builds require ordinary tables, so use the export procedure to keep events written since upgrading. The Java presentation/query API is intentionally removed; integrations using that API must be updated. Collection through `TemporaApi` remains.

To roll back, stop the test server, restore the previous jar and the backed-up world/config, and reinstall the same original Tempora version on the client. Do not mix the original client-required build with this fork unintentionally.
