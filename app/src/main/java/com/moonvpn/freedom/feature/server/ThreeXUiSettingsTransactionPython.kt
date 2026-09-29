package com.moonvpn.freedom.feature.server

internal object ThreeXUiSettingsTransactionPython {
    val script = """
import contextlib
import io
import pathlib
import shutil
import sqlite3
import sys
import tempfile


class SafeSettingsError(RuntimeError):
    pass


def valid_shadowsocks_key(value, size):
    try:
        return len(base64.b64decode(value or "", validate=True)) == size
    except (ValueError, TypeError):
        return False


def check_shadowsocks_keys(row):
    if row.get("protocol") != "shadowsocks":
        return
    settings = json_object(row.get("settings"))
    sizes = {"2022-blake3-aes-128-gcm": 16, "2022-blake3-aes-256-gcm": 32,
             "2022-blake3-chacha20-poly1305": 32}
    size = sizes.get(settings.get("method"))
    if size is None:
        return
    keys = [settings.get("password")]
    keys += [client.get("password") for client in settings.get("clients", [])]
    for value in keys:
        if not valid_shadowsocks_key(value, size):
            raise RuntimeError("Shadowsocks 2022 has an invalid key; existing credentials were preserved.")


original_api = api
original_payload_for = payload_for
original_save_state = save_state
prepared_payloads = {}


def payload_for(spec):
    return dict(prepared_payloads[spec["token"]])


def api(path, data=None, method=None):
    if data and (path == "/panel/api/inbounds/add" or path.startswith("/panel/api/inbounds/update/")):
        check_shadowsocks_keys(data)
        if path == "/panel/api/inbounds/add":
            # Read back a new inbound before enabling it in the running core.
            data = dict(data, enable=False)
    return original_api(path, data, method)


def save_state(state):
    # reconcile builds a candidate; only verification can commit it.
    pass


def snapshot():
    root = pathlib.Path("/var/backups/moonvpn")
    root.mkdir(mode=0o700, parents=True, exist_ok=True)
    folder = pathlib.Path(tempfile.mkdtemp(prefix="3x-settings-", dir=str(root)))
    os.chmod(folder, 0o700)
    with sqlite3.connect("file:/etc/x-ui/x-ui.db?mode=ro", uri=True) as source:
        with sqlite3.connect(str(folder / "panel.db")) as target:
            source.backup(target)
    os.chmod(folder / "panel.db", 0o600)
    paths = [STATE_PATH, TEST_LINKS_PATH, "/var/lib/moonvpn/3x-ui-domain"]
    for index, path in enumerate(paths):
        if pathlib.Path(path).is_file():
            shutil.copy2(path, folder / str(index))
    return folder, paths


def restore(saved):
    folder, paths = saved
    subprocess.run(["systemctl", "stop", "x-ui"], check=True, timeout=45)
    try:
        with sqlite3.connect(str(folder / "panel.db")) as source:
            with sqlite3.connect("/etc/x-ui/x-ui.db") as target:
                source.backup(target)
        for index, path in enumerate(paths):
            backup = folder / str(index)
            if backup.is_file():
                shutil.copy2(backup, path)
            elif pathlib.Path(path).is_file():
                pathlib.Path(path).unlink()
    finally:
        subprocess.run(["systemctl", "start", "x-ui"], check=True, timeout=45)
    for _ in range(30):
        try:
            original_api("/panel/api/inbounds/list")
            return
        except Exception:
            time.sleep(1)
    raise RuntimeError("Panel did not become ready after restoring its backup")


def wait_for_panel():
    for _ in range(45):
        try:
            original_api("/panel/api/inbounds/list")
            return
        except Exception:
            time.sleep(1)
    raise RuntimeError("Panel did not become ready after updating subscriber credentials")


def write_subscriber_passwords(changes):
    if not changes:
        return
    stopped = False
    try:
        subprocess.run(["systemctl", "stop", "x-ui"], check=True, timeout=45)
        stopped = True
        with sqlite3.connect("/etc/x-ui/x-ui.db", timeout=30) as database:
            database.execute("BEGIN IMMEDIATE")
            for email, old_password, new_password in changes:
                result = database.execute(
                    "UPDATE clients SET password = ? WHERE email = ? AND password = ?",
                    (new_password, email, old_password),
                )
                if result.rowcount != 1:
                    raise SafeSettingsError(
                        "Subscriber credentials changed before the Shadowsocks update could be applied"
                    )
    finally:
        if stopped:
            subprocess.run(["systemctl", "start", "x-ui"], check=True, timeout=45)
    wait_for_panel()


def prepare_shadowsocks_subscribers(specs):
    if not any(spec["token"] == "SHADOWSOCKS_2022" for spec in specs):
        return 0
    rows = api("/panel/api/inbounds/list").get("obj") or []
    subscribers = managed_subscribers(rows)
    changes = []
    for email, record in subscribers.items():
        if not isinstance(record, dict) or not isinstance(record.get("client"), dict):
            raise SafeSettingsError("3x-ui did not return a complete subscriber record")
        client = record["client"]
        if valid_shadowsocks_key(client.get("password"), 32):
            continue
        changes.append((email, client.get("password") or "",
                        base64.b64encode(secrets.token_bytes(32)).decode("ascii")))

    # Updating a global client through 3x-ui restarts Xray inside the HTTP request.
    # Some releases close that request before returning a response. Apply this one
    # field while the service is stopped, then verify it through the public API.
    write_subscriber_passwords(changes)
    for email, _, expected_password in changes:
        saved_client = (api("/panel/api/clients/get/" +
                            urllib.parse.quote(email, safe="")).get("obj") or {}).get("client") or {}
        if saved_client.get("password") != expected_password or not valid_shadowsocks_key(
                saved_client.get("password"), 32):
            raise SafeSettingsError("3x-ui did not save a compatible Shadowsocks 2022 key")
        client = subscribers[email]["client"]
        for field in ("email", "subId", "id", "uuid", "auth", "secret", "expiryTime",
                      "totalGB", "enable"):
            if client.get(field) != saved_client.get(field):
                raise SafeSettingsError("Subscriber identity or limits changed while preparing Shadowsocks 2022")
    return len(changes)


def verify_settings(state):
    rows = api("/panel/api/inbounds/list").get("obj") or []
    ids = []
    for entry in state["inbounds"]:
        inbound = next((row for row in rows if int(row.get("id") or 0) == int(entry["id"])), None)
        if inbound is None:
            raise SafeSettingsError("Selected inbound is missing: " + entry["token"])
        try:
            assert_matching_inbound(inbound, entry)
        except Exception:
            raise SafeSettingsError("Selected inbound does not match its saved settings: " + entry["token"])
        hosts = api("/panel/api/hosts/byInbound/" + str(entry["id"])).get("obj") or []
        for expected in entry["hosts"]:
            actual = next((row for row in hosts if row.get("remark") == expected["remark"]), None)
            if actual is None or host_values(actual) != [expected["address"]] or bool(actual.get("isDisabled")):
                raise SafeSettingsError("Host model was not saved for " + entry["token"])
        ids.append(int(entry["id"]))

    for _ in range(30):
        if all(listener_present(int(entry["port"]), kind)
               for entry in state["inbounds"] for kind in entry["listenKinds"]):
            break
        time.sleep(1)
    else:
        raise SafeSettingsError("One or more selected inbound ports did not start")

    suffix = secrets.token_hex(5)
    test_email = "moon_verify_" + suffix
    test_sub_id = "moonverify" + suffix
    links = []
    added = False
    try:
        api("/panel/api/clients/add", {
            "client": {
                "email": test_email,
                "subId": test_sub_id,
                "id": str(uuid.uuid4()),
                "password": base64.b64encode(secrets.token_bytes(32)).decode("ascii"),
                "auth": secrets.token_hex(16),
                "security": "auto",
                "totalGB": 0,
                "expiryTime": int((time.time() + 600) * 1000),
                "tgId": 0,
                "limitIp": 0,
                "enable": True,
            },
            "inboundIds": ids,
        })
        added = True
        attached = api("/panel/api/clients/get/" + urllib.parse.quote(test_email, safe="")).get("obj") or {}
        if not set(ids).issubset({int(value) for value in attached.get("inboundIds", [])}):
            raise SafeSettingsError("The temporary subscription was not attached to every selected inbound")
        links = api("/panel/api/clients/subLinks/" + urllib.parse.quote(test_sub_id, safe="")).get("obj") or []
        expected_addresses = [state["mainAddress"]]
        if state.get("relayEnabled"):
            expected_addresses.insert(0, state["relayAddress"])
        for entry in state["inbounds"]:
            try:
                candidates = [link for link in links if subscription_port(link) == int(entry["port"])]
            except Exception:
                raise SafeSettingsError("3x-ui returned an invalid subscription link")
            addresses = [link_address(link) for link in candidates]
            if any(address not in addresses for address in expected_addresses):
                raise SafeSettingsError("Subscription link was not generated for " + entry["token"])
    finally:
        if added:
            api("/panel/api/clients/del/" + urllib.parse.quote(test_email, safe=""), method="POST")

    refreshed = api("/panel/api/inbounds/list").get("obj") or []
    for entry in state["inbounds"]:
        inbound = next(row for row in refreshed if int(row.get("id") or 0) == int(entry["id"]))
        settings = json_object(inbound.get("settings"))
        if any(client.get("email") == test_email for client in settings.get("clients", [])):
            raise SafeSettingsError("The temporary verification user was not deleted")

    with open(TEST_LINKS_PATH, "w", encoding="utf-8") as output:
        json.dump(links, output)
    os.chmod(TEST_LINKS_PATH, 0o600)
    ufw = subprocess.run(["sh", "-c", "command -v ufw >/dev/null && ufw status"],
                         text=True, capture_output=True)
    if ufw.returncode == 0 and "Status: active" in ufw.stdout:
        for entry in state["inbounds"]:
            for kind in entry["listenKinds"]:
                subprocess.run(["ufw", "allow", str(entry["port"]) + "/" + kind,
                                "comment", "MoonVPN 3x-ui " + entry["token"]], check=True)
    for entry in state["inbounds"]:
        print("MOON_INBOUND=" + entry["token"] + ":" + str(entry["port"]))
    routes_per_inbound = 2 if state.get("relayEnabled") else 1
    print("MOON_ROUTE_MODELS=" + str(len(state["inbounds"]) * routes_per_inbound))
    print("MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted")


def apply_settings():
    saved = None
    stage = "Checking the existing panel"
    try:
        specs = requested_specs()
        rows = api("/panel/api/inbounds/list").get("obj") or []
        for spec in specs:
            existing = next((row for row in rows if row.get("remark") in
                             ("MoonGate " + spec["token"], "MoonVPN " + spec["token"])), None)
            if existing is not None:
                check_shadowsocks_keys(existing)
            else:
                prepared_payloads[spec["token"]] = original_payload_for(spec)
                check_shadowsocks_keys(prepared_payloads[spec["token"]])
        stage = "Saving the current panel configuration"
        saved = snapshot()
        stage = "Preparing Shadowsocks 2022 subscriber keys"
        refreshed_credentials = prepare_shadowsocks_subscribers(specs)
        stage = "Applying selected inbounds"
        state = reconcile(specs)
        stage = "Verifying selected inbounds and subscriptions"
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            verify_settings(state)
        # Verify again after deleting the temporary test user: an empty inbound
        # must remain usable and must not take the rest of the core down.
        api("/panel/api/server/restartXrayService", {})
        for _ in range(30):
            if all(listener_present(entry["port"], kind)
                   for entry in state["inbounds"] for kind in entry["listenKinds"]):
                time.sleep(2)
                if all(listener_present(entry["port"], kind)
                       for entry in state["inbounds"] for kind in entry["listenKinds"]):
                    break
            time.sleep(1)
        else:
            raise RuntimeError("A selected inbound stopped after the test user was removed")
        stage = "Saving verified settings"
        original_save_state(state)
        print(output.getvalue(), end="")
        print("MOON_SS2022_KEYS_REFRESHED=" + str(refreshed_credentials))
        return 0
    except Exception as error:
        # API errors can contain credentials; publish only our stage and known key error.
        if "invalid key" in str(error):
            reason = "Shadowsocks 2022 key validation failed"
        elif isinstance(error, SafeSettingsError):
            reason = str(error)
        else:
            reason = type(error).__name__
        print("MOON_SETTINGS_ERROR=" + stage + " failed: " + reason, file=sys.stderr)
        if saved is not None:
            try:
                restore(saved)
                print("MOON_SETTINGS_ROLLBACK=Previous panel and saved settings were restored.", file=sys.stderr)
            except Exception:
                print("MOON_SETTINGS_ROLLBACK=Restore failed. Backup retained at " + str(saved[0]), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(apply_settings())
    """.trimIndent()
}
