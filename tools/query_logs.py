"""Run read-only SQLite queries on Tempora logs, including compressed events."""

import argparse
import os
import sqlite3
import struct
import tempfile
import zlib
from pathlib import Path


def unpack(data, size):
    if not 0 <= size <= 2 * 1024 * 1024:
        raise ValueError("invalid event block size")
    if len(data) == size:
        return data
    decoder = zlib.decompressobj()
    raw = decoder.decompress(data, size + 1)
    if len(raw) != size or not decoder.eof or decoder.unused_data:
        raise ValueError("damaged event block")
    return raw


def register_readers(db):
    db.create_function("sqlar_uncompress", 2, unpack, deterministic=True)
    db.create_function("ieee754_from_blob", 1, lambda b: struct.unpack(">d", b)[0], deterministic=True)
    if sqlite3.sqlite_version_info < (3, 41, 0):
        db.create_function("unhex", 1, lambda s: bytes.fromhex(s), deterministic=True)


def connect(path):
    db = sqlite3.connect(Path(path).resolve().as_uri() + "?mode=ro", uri=True)
    register_readers(db)
    db.execute("PRAGMA query_only=ON")
    return db


def export(source, target):
    if target.exists():
        raise FileExistsError(target)
    with tempfile.NamedTemporaryFile(dir=target.parent, prefix=".tempora-export-", delete=False) as stage:
        staged = Path(stage.name)
    try:
        out = sqlite3.connect(staged)
        try:
            source.backup(out, name="main")
            register_readers(out)
            out.execute("PRAGMA journal_mode=DELETE")
            blocks = out.execute("SELECT 1 FROM sqlite_schema WHERE name='TemporaBlocksV1'").fetchone()
            if blocks:
                name, = out.execute(
                    "SELECT name FROM sqlite_schema WHERE type='view' AND sql LIKE '%FROM TemporaBlocksV1 b,%'"
                ).fetchone()
                table = '"' + name.replace('"', '""') + '"'
                with out:
                    expected, = out.execute("SELECT count(*) FROM " + table).fetchone()
                    out.execute("INSERT INTO TemporaRecent SELECT * FROM " + table
                                + " WHERE eventID NOT IN (SELECT eventID FROM TemporaRecent)")
                    if out.execute("SELECT count(*) FROM TemporaRecent").fetchone() != (expected,):
                        raise ValueError("restored event count differs")
                    out.execute("PRAGMA legacy_alter_table=ON")
                    out.execute("DROP VIEW " + table)
                    out.execute("DROP TABLE TemporaBlocksV1")
                    out.execute("ALTER TABLE TemporaRecent RENAME TO " + table)
                out.execute("VACUUM")
            if out.execute("PRAGMA integrity_check").fetchall() != [("ok",)]:
                raise ValueError("restored database failed integrity_check")
        finally:
            out.close()
        # Publish only a complete database. Both operations fail if a concurrent export won.
        if os.name == "nt":
            os.rename(staged, target)
        else:
            os.link(staged, target)
    finally:
        staged.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("sql", nargs="?")
    action.add_argument("--export", type=Path, metavar="NEW_DB")
    args = parser.parse_args()
    db = connect(args.database)
    try:
        if args.export:
            export(db, args.export)
            return
        players = args.database.with_name("Players.db")
        if players.is_file() and players.resolve() != args.database.resolve():
            db.execute("ATTACH DATABASE ? AS player_map", (players.resolve().as_uri() + "?mode=ro",))
        rows = db.execute(args.sql)
        if rows.description:
            print("\t".join(col[0] for col in rows.description))
        for row in rows:
            print("\t".join(value.hex() if isinstance(value, bytes) else str(value) for value in row))
    finally:
        db.close()


if __name__ == "__main__":
    main()
