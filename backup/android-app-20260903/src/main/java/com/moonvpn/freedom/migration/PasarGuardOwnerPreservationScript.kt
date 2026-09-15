package com.moonvpn.freedom.migration

internal object PasarGuardOwnerPreservationScript {
    val shellBlock = """
        # Importing Marzban's database also imports its old admins.
        # Preserve the freshly configured PasarGuard owner row so
        # Android can continue with the credentials the user just
        # supplied, without exposing or resetting any secret.
        moon_stage="destination owner preservation"
        docker compose down >/dev/null 2>&1 || true
        python3 - "${'$'}destination_backup" <<'PY_OWNER'
        import os, sqlite3, sys

        current = sqlite3.connect("/var/lib/pasarguard/db.sqlite3")
        current.execute("attach database ? as destination", (sys.argv[1],))
        current.row_factory = sqlite3.Row
        owner = os.environ["MOON_PG_OWNER"]
        current_tables = {row[0] for row in current.execute(
            "select name from sqlite_master where type='table'")}
        destination_columns = {row[1] for row in current.execute(
            "pragma destination.table_info(admins)")}
        current_columns = [row[1] for row in current.execute("pragma table_info(admins)")]
        columns = [name for name in current_columns
                   if name != "id" and name in destination_columns]
        quoted = ",".join('"' + name.replace('"', '""') + '"' for name in columns)
        row = current.execute(
            "select " + quoted + " from destination.admins where username=?",
            (owner,)).fetchone()
        if row is None:
            raise RuntimeError("The protected destination owner row is missing")
        current.execute("delete from admins where username=?", (owner,))
        values = list(row)
        if "role_id" in columns and "roles" in current_tables:
            role_index = columns.index("role_id")
            role_exists = current.execute(
                "select 1 from roles where id=?", (values[role_index],)).fetchone()
            if role_exists is None:
                fallback_role = current.execute(
                    "select id from roles order by id limit 1").fetchone()
                if fallback_role is None:
                    raise RuntimeError("PasarGuard owner role is missing after migration")
                values[role_index] = fallback_role[0]
        placeholders = ",".join("?" for _ in columns)
        current.execute(
            "insert into admins (" + quoted + ") values (" + placeholders + ")",
            values)
        current.commit()
        assert current.execute(
            "select count(*) from admins where username=?", (owner,)).fetchone()[0] == 1
        current.close()
        PY_OWNER
        docker compose up -d
        for attempt in ${'$'}(seq 1 180); do
          curl -fsS http://127.0.0.1:8100/ >/dev/null 2>&1 && break
          sleep 2
        done
        curl -fsS http://127.0.0.1:8100/ >/dev/null
    """.trimIndent()
}
