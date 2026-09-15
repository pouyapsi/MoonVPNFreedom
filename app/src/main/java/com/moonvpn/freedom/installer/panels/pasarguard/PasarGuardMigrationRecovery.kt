package com.moonvpn.freedom.installer.panels.pasarguard

/**
 * Repairs only the two safe SQLite states left by an interrupted Alembic
 * batch migration. The database is checkpointed and backed up before any DDL.
 */
internal object PasarGuardMigrationRecovery {
    val shellFunction = """
        repair_interrupted_sqlite_migration() {
          db=/var/lib/pasarguard/db.sqlite3
          [ -s "${'$'}db" ] || return 0
          python3 - <<'PY_SQLITE_REPAIR'
        import datetime, os, re, shutil, sqlite3

        db = "/var/lib/pasarguard/db.sqlite3"
        prefix = "_alembic_tmp_"
        connection = sqlite3.connect(db, timeout=30)
        integrity = connection.execute("pragma integrity_check").fetchone()[0]
        if integrity != "ok":
            raise RuntimeError("PasarGuard SQLite integrity check failed: " + integrity)
        tables = {row[0] for row in connection.execute(
            "select name from sqlite_master where type='table'")}
        temporary = sorted(name for name in tables if name.startswith(prefix))
        if not temporary:
            connection.close()
            raise SystemExit(0)
        for name in temporary:
            if not re.fullmatch(r"_alembic_tmp_[A-Za-z0-9_]+", name):
                raise RuntimeError("Unsafe temporary migration table name: " + name)
        connection.execute("pragma wal_checkpoint(full)")
        connection.close()

        os.makedirs("/var/backups/moonvpn", mode=0o700, exist_ok=True)
        stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
        backup = f"/var/backups/moonvpn/pasarguard-db-before-migration-repair-{stamp}.sqlite3"
        shutil.copy2(db, backup)
        os.chmod(backup, 0o600)

        actions = []
        connection = sqlite3.connect(db, timeout=30)
        try:
            connection.execute("pragma foreign_keys=off")
            for name in temporary:
                original = name[len(prefix):]
                if original in tables:
                    # Alembic stopped before replacing the original table. Its
                    # temporary copy may be partial, so discard only the copy.
                    connection.execute(f'DROP TABLE "{name}"')
                    actions.append("discarded partial " + name)
                else:
                    # Alembic already dropped the original after copying all
                    # rows, but stopped before the final rename. Finish exactly
                    # that final SQLite batch step without losing the copied data.
                    connection.execute(f'ALTER TABLE "{name}" RENAME TO "{original}"')
                    actions.append("restored " + original)
            connection.commit()
            repaired = connection.execute("pragma integrity_check").fetchone()[0]
            foreign_key_errors = connection.execute("pragma foreign_key_check").fetchall()
        finally:
            connection.close()
        if repaired != "ok" or foreign_key_errors:
            for suffix in ("-wal", "-shm"):
                try:
                    os.remove(db + suffix)
                except FileNotFoundError:
                    pass
            shutil.copy2(backup, db)
            raise RuntimeError(
                "SQLite repair verification failed; protected backup was restored")
        print("MoonVPN recovered interrupted Alembic state: " + "; ".join(actions))
        print("Protected database backup: " + backup)
        PY_SQLITE_REPAIR
        }
    """.trimIndent()
}
