package com.moonvpn.freedom.installer.panels.threexui

/**
 * Runs on the managed server. Keeping it separate from the installer shell makes the
 * multi-inbound/dual-route reconciliation independently testable and replaceable.
 */
internal object ThreeXUiProvisioningPython {
    val script = """
import base64
import hashlib
import json
import os
import re
import secrets
import ssl
import subprocess
import time
import urllib.parse
import urllib.request

STATE_PATH = "/var/lib/moonvpn/3x-ui-provisioning.json"
TEST_LINKS_PATH = "/var/lib/moonvpn/3x-ui-test-links.json"
ALLOWED = {
    "VLESS_REALITY": ("vless", "tcp", "reality", ["tcp"]),
    "VLESS_XHTTP": ("vless", "xhttp", "tls", ["tcp"]),
    "VLESS_GRPC": ("vless", "grpc", "tls", ["tcp"]),
    "VMESS_WEBSOCKET": ("vmess", "ws", "tls", ["tcp"]),
    "TROJAN_TLS": ("trojan", "tcp", "tls", ["tcp"]),
    "SHADOWSOCKS_2022": ("shadowsocks", "tcp", "none", ["tcp", "udp"]),
    "HYSTERIA2": ("hysteria", "hysteria", "tls", ["udp"]),
    "WIREGUARD": ("wireguard", "", "none", ["udp"]),
}

base = os.environ["MOON_XUI_BASE"].rstrip("/")
token = os.environ["MOON_XUI_TOKEN"]
domain = os.environ["MOON_XUI_DOMAIN"].strip().lower().rstrip(".")
main_address = os.environ["MOON_XUI_MAIN_ADDRESS"].strip().lower().rstrip(".")
relay_enabled = os.environ.get("MOON_XUI_RELAY_ENABLED", "0") == "1"
certificate = os.environ["MOON_XUI_CERT"]
key = os.environ["MOON_XUI_KEY"]
action = os.environ.get("MOON_XUI_ACTION", "verify")
context = ssl._create_unverified_context()


def api(path, data=None, method=None):
    body = None if data is None else json.dumps(data, separators=(",", ":")).encode()
    request = urllib.request.Request(
        base + path,
        data=body,
        headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"},
        method=method or ("POST" if body is not None else "GET"),
    )
    with urllib.request.urlopen(request, context=context, timeout=45) as response:
        result = json.load(response)
    if result.get("success") is False:
        raise RuntimeError(result.get("msg") or path + " failed")
    return result


def json_object(value):
    if isinstance(value, dict):
        return value
    if isinstance(value, str) and value.strip():
        parsed = json.loads(value)
        return parsed if isinstance(parsed, dict) else {}
    return {}


def requested_specs():
    encoded = os.environ.get("MOON_XUI_SPEC64", "").strip()
    if not encoded:
        return []
    raw = base64.b64decode(encoded).decode("utf-8")
    result = []
    seen_tokens = set()
    seen_ports = set()
    for line in raw.splitlines():
        if not line.strip():
            continue
        parts = line.split("|", 1)
        if len(parts) != 2 or parts[0] not in ALLOWED:
            raise RuntimeError("Unsupported 3x-ui inbound specification: " + line)
        port = int(parts[1])
        if port < 1024 or port > 65535 or parts[0] in seen_tokens or port in seen_ports:
            raise RuntimeError("Invalid or duplicate 3x-ui inbound specification: " + line)
        seen_tokens.add(parts[0])
        seen_ports.add(port)
        result.append({"token": parts[0], "port": port})
    if not result:
        raise RuntimeError("No 3x-ui inbound was selected")
    return result


def tls_settings(alpn=None):
    return {
        "serverName": domain,
        "minVersion": "1.2",
        "maxVersion": "1.3",
        "rejectUnknownSni": False,
        "disableSystemRoot": False,
        "enableSessionResumption": True,
        "alpn": alpn or ["h2", "http/1.1"],
        "certificates": [{
            "certificateFile": certificate,
            "keyFile": key,
            "ocspStapling": 3600,
            "oneTimeLoading": False,
            "usage": "encipherment",
            "buildChain": False,
        }],
        "settings": {
            "fingerprint": "chrome",
            "echConfigList": "",
            "pinnedPeerCertSha256": [],
            "verifyPeerCertByName": "",
        },
    }


def wireguard_private_key():
    der = subprocess.check_output(
        ["openssl", "genpkey", "-algorithm", "X25519", "-outform", "DER"],
        stderr=subprocess.DEVNULL,
    )
    if len(der) < 32:
        raise RuntimeError("OpenSSL did not generate a WireGuard key")
    return base64.b64encode(der[-32:]).decode("ascii")


def payload_for(spec):
    name = spec["token"]
    port = spec["port"]
    protocol, network, security, _ = ALLOWED[name]
    slug = hashlib.sha256((domain + "|" + name).encode()).hexdigest()[:12]
    settings = {"clients": []}
    stream = {"network": network, "security": security} if network else {"security": security}

    if protocol == "vless":
        settings.update({"decryption": "none", "encryption": "none", "fallbacks": []})
    elif protocol == "trojan":
        settings["fallbacks"] = []
    elif protocol == "shadowsocks":
        settings.update({
            "method": "2022-blake3-aes-256-gcm",
            "password": base64.b64encode(secrets.token_bytes(32)).decode("ascii"),
            "network": "tcp,udp",
            "ivCheck": False,
        })
    elif protocol == "hysteria":
        settings["version"] = 2
    elif protocol == "wireguard":
        settings.update({
            "mtu": 1420,
            "secretKey": wireguard_private_key(),
            "peers": [],
            "noKernelTun": False,
            "subnetIp": "10.0.0.0",
            "subnetCidr": 24,
        })

    if name == "VLESS_REALITY":
        pair = api("/panel/api/server/getNewX25519Cert").get("obj") or {}
        if not pair.get("privateKey") or not pair.get("publicKey"):
            raise RuntimeError("3x-ui did not generate the Reality key pair")
        cover = "www.cloudflare.com"
        stream.update({
            "tcpSettings": {"acceptProxyProtocol": False, "header": {"type": "none"}},
            "realitySettings": {
                "show": False,
                "xver": 0,
                "target": cover + ":443",
                "serverNames": [cover],
                "privateKey": pair["privateKey"],
                "shortIds": [secrets.token_hex(8)],
                "settings": {
                    "publicKey": pair["publicKey"],
                    "fingerprint": "chrome",
                    "serverName": cover,
                    "spiderX": "/" + slug,
                },
            },
        })
    elif name == "VLESS_XHTTP":
        stream.update({
            "xhttpSettings": {
                "path": "/moon-" + slug + "/",
                "host": domain,
                "mode": "auto",
                "xPaddingBytes": "100-1000",
                "noSSEHeader": False,
                "scMaxBufferedPosts": 30,
                "scStreamUpServerSecs": "20-80",
                "headers": {},
            },
            "tlsSettings": tls_settings(),
        })
    elif name == "VLESS_GRPC":
        stream.update({
            "grpcSettings": {"serviceName": "moon-" + slug, "authority": domain, "multiMode": False},
            "tlsSettings": tls_settings(),
        })
    elif name == "VMESS_WEBSOCKET":
        stream.update({
            "wsSettings": {
                "acceptProxyProtocol": False,
                "path": "/moon-" + slug + "/",
                "host": domain,
                "headers": {},
                "heartbeatPeriod": 0,
            },
            "tlsSettings": tls_settings(),
        })
    elif name == "TROJAN_TLS":
        stream.update({
            "tcpSettings": {"acceptProxyProtocol": False, "header": {"type": "none"}},
            "tlsSettings": tls_settings(),
        })
    elif name == "SHADOWSOCKS_2022":
        stream["tcpSettings"] = {"acceptProxyProtocol": False, "header": {"type": "none"}}
    elif name == "HYSTERIA2":
        stream.update({
            "hysteriaSettings": {
                "version": 2,
                "udpIdleTimeout": 60,
                "masquerade": {"type": ""},
            },
            "tlsSettings": tls_settings(["h3"]),
        })

    sniffing = {
        "enabled": protocol not in ("hysteria", "wireguard"),
        "destOverride": ["http", "tls", "quic"],
        "metadataOnly": False,
        "routeOnly": False,
    }
    return {
        "up": 0,
        "down": 0,
        "enable": True,
        "remark": "MoonGate " + name,
        "listen": "",
        "port": port,
        "protocol": protocol,
        "expiryTime": 0,
        "total": 0,
        "trafficReset": "never",
        "trafficResetDay": 1,
        "lastTrafficResetTime": 0,
        "settings": json.dumps(settings, separators=(",", ":")),
        "streamSettings": json.dumps(stream, separators=(",", ":")),
        "sniffing": "" if protocol in ("hysteria", "wireguard") else json.dumps(sniffing, separators=(",", ":")),
        "tag": "",
        "shareAddrStrategy": "listen",
        "shareAddr": "",
        "subSortIndex": 1,
        "disableFlow": False,
    }


def assert_matching_inbound(row, spec):
    expected_protocol, expected_network, expected_security, _ = ALLOWED[spec["token"]]
    stream = json_object(row.get("streamSettings"))
    actual_network = stream.get("network") or stream.get("method") or ""
    if row.get("protocol") != expected_protocol or int(row.get("port") or 0) != spec["port"]:
        raise RuntimeError("Existing MoonGate inbound does not match " + spec["token"])
    if expected_network and actual_network != expected_network:
        raise RuntimeError("Existing MoonGate transport does not match " + spec["token"])
    if (stream.get("security") or "none") != expected_security:
        raise RuntimeError("Existing MoonGate security does not match " + spec["token"])


def route_fields(row):
    stream = json_object(row.get("streamSettings"))
    network = stream.get("network") or stream.get("method") or ""
    security = stream.get("security") or "none"
    path = ""
    host_header = ""
    if network == "ws":
        block = json_object(stream.get("wsSettings"))
        path, host_header = block.get("path") or "", block.get("host") or domain
    elif network == "xhttp":
        block = json_object(stream.get("xhttpSettings"))
        path, host_header = block.get("path") or "", block.get("host") or domain
    elif network == "grpc":
        block = json_object(stream.get("grpcSettings"))
        path = block.get("serviceName") or ""
    if security == "reality":
        reality = json_object(stream.get("realitySettings"))
        names = reality.get("serverNames") or []
        sni = names[0] if names else domain
        alpn = []
    elif security == "tls":
        tls = json_object(stream.get("tlsSettings"))
        sni = tls.get("serverName") or domain
        alpn = tls.get("alpn") or (["h3"] if network == "hysteria" else ["h2", "http/1.1"])
    else:
        sni, alpn = "", []
    return {
        "security": security,
        "sni": sni,
        "hostHeader": host_header,
        "path": path,
        "alpn": alpn,
        "fingerprint": "chrome" if security in ("tls", "reality") else "",
    }


def host_values(row):
    values = row.get("hosts")
    if isinstance(values, list):
        port = int(row.get("port") or 0)
        suffix = ":" + str(port) if port else ""
        normalized = []
        for value in values:
            value = str(value or "").strip()
            if port and value.startswith("[") and value.endswith("]" + suffix):
                value = value[1:-(len(suffix) + 1)]
            elif port and suffix and value.endswith(suffix):
                value = value[:-len(suffix)]
            if value:
                normalized.append(value)
        return normalized
    address = row.get("address")
    return [address] if isinstance(address, str) and address else []


def upsert_host(inbound, spec, route_name, address, tags, reusable_remark=None):
    route = route_fields(inbound)
    remark = "MoonGate " + route_name + " " + spec["token"]
    legacy_remark = "MoonVPN " + route_name + " " + spec["token"]
    payload = {
        "inboundIds": [int(inbound["id"])],
        "remark": remark,
        "serverDescription": "MoonGate " + route_name,
        "isDisabled": False,
        "isHidden": False,
        "hosts": [address],
        "port": spec["port"],
        "security": route["security"],
        "sni": route["sni"],
        "hostHeader": route["hostHeader"],
        "path": route["path"],
        "alpn": route["alpn"],
        "fingerprint": route["fingerprint"],
        "overrideSniFromAddress": False,
        "keepSniBlank": False,
        "allowInsecure": False,
        "tags": tags,
    }
    hosts = api("/panel/api/hosts/byInbound/" + str(inbound["id"])).get("obj") or []
    current = next((item for item in hosts if item.get("remark") == remark), None)
    if current is None:
        current = next((item for item in hosts if item.get("remark") == legacy_remark), None)
    if current is None and reusable_remark:
        current = next((item for item in hosts if item.get("remark") == reusable_remark), None)
    if current is None:
        api("/panel/api/hosts/add", payload)
    else:
        group_id = current.get("groupId") or current.get("group_id")
        if not group_id:
            raise RuntimeError("3x-ui returned a Host without groupId")
        exact = (
            current.get("remark") == remark
            and host_values(current) == [address]
            and int(current.get("port") or 0) == spec["port"]
            and (current.get("security") or "same") == route["security"]
            and (current.get("sni") or "") == route["sni"]
            and (current.get("hostHeader") or "") == route["hostHeader"]
            and (current.get("path") or "") == route["path"]
            and not bool(current.get("isDisabled"))
        )
        if not exact:
            api("/panel/api/hosts/update/" + urllib.parse.quote(str(group_id), safe=""), payload)
    return {"remark": remark, "address": address, **route}


def save_state(state):
    os.makedirs(os.path.dirname(STATE_PATH), exist_ok=True)
    temporary = STATE_PATH + ".tmp"
    with open(temporary, "w", encoding="utf-8") as output:
        json.dump(state, output, separators=(",", ":"), sort_keys=True)
    os.chmod(temporary, 0o600)
    os.replace(temporary, STATE_PATH)


def load_state():
    with open(STATE_PATH, encoding="utf-8") as source:
        value = json.load(source)
    if not isinstance(value, dict) or not value.get("inbounds"):
        raise RuntimeError("3x-ui provisioning state is incomplete")
    return value


def same_requested_plan(state, specs):
    actual = [(entry.get("token"), int(entry.get("port") or 0)) for entry in state.get("inbounds", [])]
    expected = [(entry["token"], entry["port"]) for entry in specs]
    return (
        actual == expected
        and bool(state.get("relayEnabled")) == relay_enabled
        and state.get("relayAddress") == domain
        and state.get("mainAddress") == main_address
    )


def reconcile(specs):
    rows = api("/panel/api/inbounds/list").get("obj") or []
    created_any = False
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
    save_state(state)
    if created_any:
        api("/panel/api/server/restartXrayService", {})
        time.sleep(2)
    return state


def listener_present(port, kind):
    flag = "-lun" if kind == "udp" else "-lnt"
    output = subprocess.check_output(["ss", "-H", flag], text=True, stderr=subprocess.STDOUT)
    return re.search(r":" + str(port) + r"(?:\s|$)", output) is not None


def link_address(link):
    try:
        if link.startswith("vmess://"):
            encoded = link[len("vmess://"):].split("#", 1)[0]
            decoded = base64.urlsafe_b64decode(encoded + "=" * (-len(encoded) % 4))
            return str(json.loads(decoded).get("add") or "")
        parsed = urllib.parse.urlsplit(link)
        if parsed.hostname:
            return parsed.hostname
        match = re.search(r"@([^:/?#]+)(?::[0-9]+)?", link)
        return match.group(1) if match else ""
    except Exception:
        return ""


def verify(state):
    rows = api("/panel/api/inbounds/list").get("obj") or []
    ids = []
    for entry in state["inbounds"]:
        inbound = next((row for row in rows if int(row.get("id") or 0) == int(entry["id"])), None)
        if inbound is None:
            raise RuntimeError("Selected 3x-ui inbound is missing: " + entry["token"])
        assert_matching_inbound(inbound, entry)
        hosts = api("/panel/api/hosts/byInbound/" + str(entry["id"])).get("obj") or []
        for expected in entry["hosts"]:
            actual = next((row for row in hosts if row.get("remark") == expected["remark"]), None)
            if actual is None or host_values(actual) != [expected["address"]] or bool(actual.get("isDisabled")):
                raise RuntimeError("Missing " + expected["remark"])
        ids.append(int(entry["id"]))

    for _ in range(30):
        if all(
            listener_present(int(entry["port"]), kind)
            for entry in state["inbounds"]
            for kind in entry["listenKinds"]
        ):
            break
        time.sleep(1)
    else:
        raise RuntimeError("One or more selected 3x-ui listeners did not start")

    test_email = "moon_verify_" + secrets.token_hex(5)
    before_links = api("/panel/api/inbounds/allLinks").get("obj") or []
    links = []
    added = False
    try:
        api("/panel/api/clients/add", {
            "client": {
                "email": test_email,
                "totalGB": 0,
                "expiryTime": int((time.time() + 600) * 1000),
                "tgId": 0,
                "limitIp": 0,
                "enable": True,
            },
            "inboundIds": ids,
        })
        added = True
        after_links = api("/panel/api/inbounds/allLinks").get("obj") or []
        existing = set(before_links)
        links = [link for link in after_links if link not in existing]
        routes_per_inbound = 2 if state.get("relayEnabled") else 1
        expected_count = len(state["inbounds"]) * routes_per_inbound
        if len(links) < expected_count:
            raise RuntimeError(
                "3x-ui generated " + str(len(links)) + " test links; expected at least " +
                str(expected_count)
            )
        addresses = [link_address(link) for link in links]
        if any(address in ("", "localhost", "127.0.0.1") for address in addresses):
            raise RuntimeError("3x-ui generated a test link with an invalid public address")
        expected_addresses = [state["mainAddress"]]
        if state.get("relayEnabled"):
            expected_addresses.insert(0, state["relayAddress"])
        for expected_address in expected_addresses:
            if addresses.count(expected_address) < len(state["inbounds"]):
                raise RuntimeError("3x-ui did not generate every " + expected_address + " route")
    finally:
        if added:
            api("/panel/api/clients/del/" + urllib.parse.quote(test_email, safe=""), method="POST")

    refreshed = api("/panel/api/inbounds/list").get("obj") or []
    for entry in state["inbounds"]:
        inbound = next(row for row in refreshed if int(row.get("id") or 0) == int(entry["id"]))
        settings = json_object(inbound.get("settings"))
        if any(client.get("email") == test_email for client in settings.get("clients", [])):
            raise RuntimeError("The temporary 3x-ui test client was not deleted")

    with open(TEST_LINKS_PATH, "w", encoding="utf-8") as output:
        json.dump(links, output)
    os.chmod(TEST_LINKS_PATH, 0o600)

    ufw = subprocess.run(["sh", "-c", "command -v ufw >/dev/null && ufw status"],
                         text=True, capture_output=True)
    if ufw.returncode == 0 and "Status: active" in ufw.stdout:
        for entry in state["inbounds"]:
            for kind in entry["listenKinds"]:
                subprocess.run(
                    ["ufw", "allow", str(entry["port"]) + "/" + kind,
                     "comment", "MoonVPN 3x-ui " + entry["token"]],
                    check=True,
                )

    for entry in state["inbounds"]:
        print("MOON_INBOUND=" + entry["token"] + ":" + str(entry["port"]))
    routes_per_inbound = 2 if state.get("relayEnabled") else 1
    print("MOON_ROUTE_MODELS=" + str(len(state["inbounds"]) * routes_per_inbound))
    print("MOON_DELIVERY_EVIDENCE=host,subscription,endpoint,user_deleted")


specs = requested_specs()
if action == "provision":
    state = reconcile(specs)
elif action == "verify-or-provision":
    state = reconcile(specs)
else:
    state = load_state()
verify(state)
    """.trimIndent()
}
