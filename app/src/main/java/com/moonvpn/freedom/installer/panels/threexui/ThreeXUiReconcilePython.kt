package com.moonvpn.freedom.installer.panels.threexui

/** Existing provisioning copied here; edits also reconcile existing subscribers. */
internal object ThreeXUiReconcilePython {
    val script = """
def is_managed(row):
    return row.get("remark") in {
        prefix + name for prefix in ("MoonGate ", "MoonVPN ") for name in ALLOWED
    }


def managed_subscribers(rows):
    emails = {
        client["email"] for row in rows if is_managed(row)
        for client in json_object(row.get("settings")).get("clients", [])
        if client.get("email") and not client["email"].startswith("moon_verify_")
    }
    # Read all identities before making changes. Attach never rotates credentials/subId.
    return {
        email: api("/panel/api/clients/get/" + urllib.parse.quote(email, safe="")).get("obj")
        for email in emails
    }


def disable_unselected(rows, specs):
    selected = {entry["token"] for entry in specs}
    changed = False
    for row in rows:
        if not is_managed(row) or row["remark"].split(" ", 1)[1] in selected or not row.get("enable"):
            continue
        # Keep the disabled inbound and its client links for safe re-selection.
        # Disabled inbounds are excluded from subscriptions by 3x-ui.
        payload = dict(row)
        payload["enable"] = False
        api("/panel/api/inbounds/update/" + str(row["id"]), payload)
        row["enable"] = False
        changed = True
    return changed


def subscription_port(link):
    if link.startswith("vmess://"):
        encoded = link[len("vmess://"):].split("#", 1)[0]
        return int(json.loads(base64.urlsafe_b64decode(encoded + "=" * (-len(encoded) % 4)))["port"])
    return urllib.parse.urlsplit(link).port


def sync_existing_subscriptions(subscribers, selected_ids, selected_ports, removed_ports):
    for email, before in subscribers.items():
        if not isinstance(before, dict) or not isinstance(before.get("client"), dict):
            raise RuntimeError("3x-ui did not return a complete subscriber record")
        path = "/panel/api/clients/" + urllib.parse.quote(email, safe="")
        existing = {int(value) for value in before.get("inboundIds", [])}
        missing = sorted(set(selected_ids) - existing)
        if missing:
            api(path + "/attach", {"inboundIds": missing})
        after = api("/panel/api/clients/get/" + urllib.parse.quote(email, safe="")).get("obj") or {}
        if not set(selected_ids).issubset({int(value) for value in after.get("inboundIds", [])}):
            raise RuntimeError("Existing subscription was not attached to every selected inbound")
        original = before["client"]
        current = after.get("client") or {}
        for field in ("subId", "id", "uuid", "password", "auth", "secret", "expiryTime", "totalGB", "enable"):
            if original.get(field) != current.get(field):
                raise RuntimeError("Subscriber identity or limits changed during inbound reconciliation")
        expires = int(original.get("expiryTime") or 0)
        limit = int(original.get("totalGB") or 0)
        usable = original.get("enable") and (expires <= 0 or expires > time.time() * 1000)
        usable = usable and (limit <= 0 or int(before.get("usedTraffic") or 0) < limit)
        if usable and original.get("subId"):
            links = api("/panel/api/clients/subLinks/" + urllib.parse.quote(original["subId"], safe="")).get("obj") or []
            ports = {subscription_port(link) for link in links}
            if not set(selected_ports).issubset(ports) or set(removed_ports).intersection(ports):
                raise RuntimeError("The existing subscription does not yet match the saved inbound selection")

def reconcile(specs):
    rows = api("/panel/api/inbounds/list").get("obj") or []
    subscribers = managed_subscribers(rows)
    old_ports = {int(row["port"]) for row in rows if is_managed(row)}
    created_any = disable_unselected(rows, specs)
    entries = []
    legacy = next((row for row in rows if row.get("remark") == "Moon VLESS TLS"), None)
    if legacy is not None:
        legacy_settings = json_object(legacy.get("settings"))
        if legacy_settings.get("clients"):
            legacy = None
    for spec in specs:
        remark = "MoonGate " + spec["token"]
        legacy_remark = "MoonVPN " + spec["token"]
        inbound = next((row for row in rows if row.get("remark") in (remark, legacy_remark)), None)
        migrated_legacy = False
        if inbound is None:
            conflict = next((row for row in rows if int(row.get("port") or 0) == spec["port"]), None)
            if legacy is not None and (conflict is None or conflict.get("id") == legacy.get("id")):
                api("/panel/api/inbounds/update/" + str(legacy["id"]), payload_for(spec))
                created_any = True
                migrated_legacy = True
                legacy = None
                rows = api("/panel/api/inbounds/list").get("obj") or []
                inbound = next((row for row in rows if row.get("remark") == remark), None)
            elif conflict is not None:
                raise RuntimeError(
                    "Port " + str(spec["port"]) + " is already used by " +
                    str(conflict.get("remark") or "another inbound")
                )
            else:
                api("/panel/api/inbounds/add", payload_for(spec))
                created_any = True
                rows = api("/panel/api/inbounds/list").get("obj") or []
                inbound = next((row for row in rows if row.get("remark") == remark), None)
            if inbound is None:
                raise RuntimeError("3x-ui did not persist " + spec["token"])
        if int(inbound.get("port") or 0) != spec["port"] or not inbound.get("enable"):
            updated = dict(inbound)
            updated["port"] = spec["port"]
            updated["enable"] = True
            api("/panel/api/inbounds/update/" + str(inbound["id"]), updated)
            created_any = True
            rows = api("/panel/api/inbounds/list").get("obj") or []
            inbound = next(row for row in rows if row["id"] == inbound["id"])
        assert_matching_inbound(inbound, spec)
        hosts = []
        if relay_enabled:
            hosts.append(upsert_host(
                inbound,
                spec,
                "Relay",
                domain,
                ["MOONVPN", "RELAY"],
                "Moon Direct TLS" if migrated_legacy else None,
            ))
        main_host = upsert_host(inbound, spec, "Main", main_address, ["MOONVPN", "MAIN"])
        hosts.append(main_host)
        entries.append({
            "token": spec["token"],
            "port": spec["port"],
            "id": int(inbound["id"]),
            "remark": remark,
            "protocol": inbound.get("protocol"),
            "listenKinds": ALLOWED[spec["token"]][3],
            "hosts": hosts,
        })
    state = {
        "version": 3,
        "relayEnabled": relay_enabled,
        "relayAddress": domain,
        "mainAddress": main_address,
        "inbounds": entries,
    }
    selected_ports = {entry["port"] for entry in entries}
    sync_existing_subscriptions(subscribers, [entry["id"] for entry in entries],
                                selected_ports, old_ports - selected_ports)
    save_state(state)
    if created_any:
        api("/panel/api/server/restartXrayService", {})
        time.sleep(2)
    return state
    """.trimIndent()
}
