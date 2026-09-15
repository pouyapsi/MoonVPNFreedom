package com.moonvpn.freedom.installer.panels.threexui

internal object ThreeXUiStateFieldsPython {
    val script = """
import json
from pathlib import Path

state = json.load(open("/var/lib/moonvpn/3x-ui-provisioning.json", encoding="utf-8"))
fallback = ""
domain_path = Path("/var/lib/moonvpn/3x-ui-domain")
if domain_path.exists():
    fallback = domain_path.read_text(encoding="utf-8").strip()
relay_address = str(state.get("relayAddress") or fallback).strip()
main_address = str(state.get("mainAddress") or relay_address or fallback).strip()
relay_enabled = "1" if state.get("relayEnabled") else "0"
if not relay_address or not main_address:
    raise SystemExit("3x-ui provisioning state is missing public addresses")
print(relay_address)
print(main_address)
print(relay_enabled)
    """.trimIndent()
}
