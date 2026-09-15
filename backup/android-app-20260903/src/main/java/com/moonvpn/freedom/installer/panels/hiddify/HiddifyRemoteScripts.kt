package com.moonvpn.freedom.installer.panels.hiddify

internal data class HiddifyInspection(
    val os: String,
    val version: String,
    val memoryKiB: Long,
    val diskKiB: Long,
    val conflictingServices: Boolean,
    val existingHiddify: Boolean,
    val ownedByMoonVpn: Boolean
) {
    companion object {
        fun parse(output: String): HiddifyInspection? {
            val values = output.lineSequence()
                .firstOrNull { it.startsWith("MOON_PREFLIGHT=") }
                ?.substringAfter('=')
                ?.split('|')
                ?.takeIf { it.size == 7 }
                ?: return null
            return HiddifyInspection(
                os = values[0],
                version = values[1],
                memoryKiB = values[2].toLongOrNull() ?: return null,
                diskKiB = values[3].toLongOrNull() ?: return null,
                conflictingServices = values[4] == "1",
                existingHiddify = values[5] == "1",
                ownedByMoonVpn = values[6] == "1"
            )
        }
    }
}

internal object HiddifyRemoteScripts {
    const val INSTALL_LOG = "/var/log/moonvpn-hiddify-install.log"
    const val OWNERSHIP_MARKER = "/var/lib/moonvpn/hiddify-new-install"
    const val PANEL_URL_FILE = "/var/lib/moonvpn/hiddify-panel-url"
    const val APPLIED_STATE_FILE = "/var/lib/moonvpn/hiddify-applied-state"

    val createBackup = """
        set -eu
        dir=/var/backups/moonvpn; mkdir -p "${'$'}dir"; stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
        archive="${'$'}dir/hiddify-${'$'}stamp.tar.gz"; paths=""
        for candidate in opt/hiddify-manager opt/hiddify-config opt/hiddify-server; do
          [ -e "/${'$'}candidate" ] && paths="${'$'}paths ${'$'}candidate"
        done
        if [ -z "${'$'}paths" ]; then echo NONE; else
          tar -C / -czf "${'$'}archive" ${'$'}paths
          chmod 600 "${'$'}archive"; sha256sum "${'$'}archive" > "${'$'}archive.sha256"
          echo "${'$'}archive"
        fi
    """.trimIndent()

    val inspect = """
        set -eu
        . /etc/os-release
        memory=${'$'}(awk '/MemTotal/{print ${'$'}2}' /proc/meminfo)
        disk=${'$'}(df -Pk / | awk 'NR==2{print ${'$'}4}')
        existing=0; owned=0; conflict=0
        if [ -d /opt/hiddify-manager ] || [ -d /opt/hiddify-config ] || \
           systemctl is-active --quiet hiddify-panel 2>/dev/null || \
           docker ps --format '{{.Names}}' 2>/dev/null | grep -qi hiddify; then
          existing=1
        fi
        if [ "${'$'}existing" -eq 1 ] && {
          [ -f "$OWNERSHIP_MARKER" ] ||
          [ -f "$PANEL_URL_FILE" ] ||
          [ -f "$INSTALL_LOG" ];
        }; then owned=1; fi
        docker ps --format '{{.Names}}' 2>/dev/null | grep -Eqi \
          'marzban|pasarguard|marzneshin|x-ui|remnawave' && conflict=1 || true
        if [ "${'$'}existing" -eq 0 ] && \
           ss -lnt 2>/dev/null | grep -Eq ':(80|443)[[:space:]]'; then
          conflict=1
        fi
        printf 'MOON_PREFLIGHT=%s|%s|%s|%s|%s|%s|%s\n' "${'$'}ID" "${'$'}VERSION_ID" \
          "${'$'}memory" "${'$'}disk" "${'$'}conflict" "${'$'}existing" "${'$'}owned"
    """.trimIndent()

    fun install(
        publicHost64: String,
        enabledSettings64: String = "",
        adminPassword64: String = ""
    ): String = lifecycle(publicHost64, enabledSettings64, adminPassword64, installIfMissing = true)

    fun verify(
        publicHost64: String,
        enabledSettings64: String = "",
        adminPassword64: String = ""
    ): String = lifecycle(publicHost64, enabledSettings64, adminPassword64, installIfMissing = false)

    private fun lifecycle(
        publicHost64: String,
        enabledSettings64: String,
        adminPassword64: String,
        installIfMissing: Boolean
    ): String = """
        set -euo pipefail
        log=$INSTALL_LOG
        marker=$OWNERSHIP_MARKER
        url_file=$PANEL_URL_FILE
        state_file=$APPLIED_STATE_FILE
        public_host=${'$'}(printf '%s' '$publicHost64' | base64 -d 2>/dev/null | tr '[:upper:]' '[:lower:]' | tr -d '[:space:]' || true)
        hiddify_profile=${'$'}(printf '%s' '$enabledSettings64' | base64 -d 2>/dev/null | tr '[:upper:]' '[:lower:]' | tr -d '[:space:]' || true)
        hiddify_admin_password=${'$'}(printf '%s' '$adminPassword64' | base64 -d 2>/dev/null || true)
        if [ "${'$'}{#hiddify_admin_password}" -lt 12 ]; then
          echo 'Hiddify requires an administrator password of at least 12 characters.' >&2
          exit 69
        fi
        install -d -m 700 /var/lib/moonvpn

        find_base() {
          for candidate in /opt/hiddify-manager /opt/hiddify-config /opt/hiddify-server; do
            if [ -d "${'$'}candidate" ]; then printf '%s\n' "${'$'}candidate"; return 0; fi
          done
          return 1
        }
        find_panel_python() {
          base="${'$'}1"
          for candidate in "${'$'}base/.venv313/bin/python" "${'$'}base/.venv/bin/python" \
            "${'$'}base/hiddify-panel/.venv/bin/python" /usr/bin/python3; do
            if [ -x "${'$'}candidate" ]; then printf '%s\n' "${'$'}candidate"; return 0; fi
          done
          return 1
        }
        healthy() {
          find_base >/dev/null 2>&1 &&
          { systemctl is-active --quiet hiddify-panel 2>/dev/null ||
            docker ps --format '{{.Names}}' 2>/dev/null | grep -qi hiddify; } &&
          ss -lnt 2>/dev/null | grep -Eq ':(80|443)[[:space:]]'
        }
        installation_exists() {
          find_base >/dev/null 2>&1 ||
          systemctl is-active --quiet hiddify-panel 2>/dev/null ||
          docker ps --format '{{.Names}}' 2>/dev/null | grep -qi hiddify
        }
        moon_owned() {
          [ -f "${'$'}marker" ] || [ -f "${'$'}url_file" ] || [ -f "${'$'}log" ]
        }
        wait_for_healthy() {
          tries="${'$'}1"
          delay="${'$'}2"
          for _ in ${'$'}(seq 1 "${'$'}tries"); do
            healthy && return 0
            sleep "${'$'}delay"
          done
          return 1
        }
        kill_process_tree() {
          pid="${'$'}1"
          [ -n "${'$'}pid" ] || return 0
          for child in ${'$'}(pgrep -P "${'$'}pid" 2>/dev/null || true); do
            kill_process_tree "${'$'}child"
          done
          kill "${'$'}pid" 2>/dev/null || true
        }
        force_kill_process_tree() {
          pid="${'$'}1"
          [ -n "${'$'}pid" ] || return 0
          for child in ${'$'}(pgrep -P "${'$'}pid" 2>/dev/null || true); do
            force_kill_process_tree "${'$'}child"
          done
          kill -9 "${'$'}pid" 2>/dev/null || true
        }
        stop_stale_installers() {
          stale_pids=${'$'}(
            ps -eo pid=,etimes=,args= | awk \
              '${'$'}2 > 480 && (${'$'}0 ~ /\/tmp\/hiddify\/hiddify_installer[.]sh/ || ${'$'}0 ~ /\/tmp\/moon-hiddify-release[.]sh/ || ${'$'}0 ~ /hiddify_installer[.]sh release --no-gui/ || ${'$'}0 ~ /cli_progress.*Hiddify Manager/) {print ${'$'}1}'
          )
          for pid in ${'$'}stale_pids; do
            [ -n "${'$'}pid" ] && kill_process_tree "${'$'}pid" || true
          done
          sleep 2
          for pid in ${'$'}stale_pids; do
            [ -n "${'$'}pid" ] && kill -0 "${'$'}pid" 2>/dev/null && force_kill_process_tree "${'$'}pid" || true
          done
        }
        panel_cli_ready() {
          base=${'$'}(find_base) || return 1
          python_bin=${'$'}(find_panel_python "${'$'}base") || return 1
          panel_workdir="${'$'}base/hiddify-panel"
          [ -d "${'$'}panel_workdir" ] || panel_workdir="${'$'}base"
          (
            cd "${'$'}panel_workdir"
            timeout 45 "${'$'}python_bin" -m hiddifypanel admin-links 2>/dev/null
          ) | grep -Eq '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}'
        }
        run_official_install() {
          : > "${'$'}log"
          TERM=xterm-256color CREATE_EASYSETUP_LINK=true \
            bash /tmp/moon-hiddify-release.sh release --no-gui >"${'$'}log" 2>&1 &
          installer_pid=${'$'}!
          ready_seen=0
          for n in ${'$'}(seq 1 150); do
            if ! kill -0 "${'$'}installer_pid" 2>/dev/null; then
              set +e
              wait "${'$'}installer_pid"
              status=${'$'}?
              set -e
              if [ "${'$'}status" -ne 0 ]; then
                if wait_for_healthy 60 5; then
                  echo 'MOON_HIDDIFY_INSTALLER_EXITED_NONZERO_BUT_HEALTHY=1' >> "${'$'}log"
                  return 0
                fi
              fi
              return "${'$'}status"
            fi
            if [ "${'$'}n" -ge 12 ] && healthy && panel_cli_ready; then
              ready_seen=${'$'}((ready_seen + 1))
            else
              ready_seen=0
            fi
            if [ "${'$'}n" -ge 18 ] && [ "${'$'}ready_seen" -ge 4 ]; then
              echo 'MOON_HIDDIFY_INSTALLER_READY_BUT_STILL_RUNNING=1' >> "${'$'}log"
              kill_process_tree "${'$'}installer_pid"
              sleep 5
              kill -0 "${'$'}installer_pid" 2>/dev/null && force_kill_process_tree "${'$'}installer_pid" || true
              wait "${'$'}installer_pid" 2>/dev/null || true
              return 0
            fi
            sleep 10
          done
          echo 'Hiddify official installer did not finish within 25 minutes.' >&2
          echo 'MOON_HIDDIFY_INSTALLER_HARD_TIMEOUT=1' >> "${'$'}log"
          ps -eo pid=,ppid=,etimes=,%cpu=,%mem=,stat=,args= | \
            grep -Ei 'hiddify|cli_progress|hiddify_installer|moon-hiddify-release' >&2 || true
          tail -n 200 "${'$'}log" >&2 || true
          kill_process_tree "${'$'}installer_pid"
          sleep 5
          kill -0 "${'$'}installer_pid" 2>/dev/null && force_kill_process_tree "${'$'}installer_pid" || true
          wait "${'$'}installer_pid" 2>/dev/null || true
          return 124
        }
        run_apply_configs() {
          base="${'$'}1"
          if [ ! -f "${'$'}base/apply_configs.sh" ]; then
            echo 'Hiddify apply_configs.sh was not found after setup finalization.' >&2
            return 69
          fi
          TERM=xterm-256color bash "${'$'}base/apply_configs.sh" --no-gui --no-log \
            >> "${'$'}log" 2>&1 &
          apply_pid=${'$'}!
          healthy_seen=0
          for n in ${'$'}(seq 1 120); do
            if ! kill -0 "${'$'}apply_pid" 2>/dev/null; then
              set +e
              wait "${'$'}apply_pid"
              status=${'$'}?
              set -e
              return "${'$'}status"
            fi
            if healthy; then
              healthy_seen=${'$'}((healthy_seen + 1))
            else
              healthy_seen=0
            fi
            if [ "${'$'}n" -ge 30 ] && [ "${'$'}healthy_seen" -ge 6 ]; then
              echo 'MOON_HIDDIFY_APPLY_READY_BUT_STILL_RUNNING=1' >> "${'$'}log"
              kill_process_tree "${'$'}apply_pid"
              sleep 5
              kill -0 "${'$'}apply_pid" 2>/dev/null && force_kill_process_tree "${'$'}apply_pid" || true
              wait "${'$'}apply_pid" 2>/dev/null || true
              return 0
            fi
            sleep 5
          done
          echo 'MOON_HIDDIFY_APPLY_HARD_TIMEOUT=1' >> "${'$'}log"
          kill_process_tree "${'$'}apply_pid"
          sleep 5
          kill -0 "${'$'}apply_pid" 2>/dev/null && force_kill_process_tree "${'$'}apply_pid" || true
          wait "${'$'}apply_pid" 2>/dev/null || true
          return 124
        }
        build_admin_candidates() {
          base="${'$'}1"
          python_bin=${'$'}(find_panel_python "${'$'}base")
          panel_workdir="${'$'}base/hiddify-panel"
          [ -d "${'$'}panel_workdir" ] || panel_workdir="${'$'}base"
          cd "${'$'}panel_workdir"
          MOON_HIDDIFY_PUBLIC_HOST="${'$'}public_host" MOON_HIDDIFY_PROFILE="${'$'}hiddify_profile" \
            MOON_HIDDIFY_ADMIN_PASSWORD="${'$'}hiddify_admin_password" "${'$'}python_bin" - <<'PY_HIDDIFY_ADMIN'
import os
import re
import subprocess
import hashlib

import hiddifypanel
from hiddifypanel.database import db
from hiddifypanel.models import AdminUser, ConfigEnum, Domain, DomainType, Proxy, hconfig, set_hconfig
from hiddifypanel import hutils
from hiddifypanel.panel import hiddify as panel_hiddify

host = os.environ.get("MOON_HIDDIFY_PUBLIC_HOST", "").strip().lower().rstrip(".")
profile_raw = os.environ.get("MOON_HIDDIFY_PROFILE", "")
admin_password = os.environ.get("MOON_HIDDIFY_ADMIN_PASSWORD", "")
if len(admin_password) < 12 or any(ord(char) < 32 or ord(char) == 127 for char in admin_password):
    raise RuntimeError("Hiddify requires an administrator password of at least 12 characters.")
requested_profiles = {part.strip() for part in profile_raw.split(",") if part.strip()}
supported_profiles = {
    "vless_reality",
    "vless_tls",
    "vless_xhttp",
    "vless_grpc",
    "vmess_ws",
    "trojan_tls",
    "shadowsocks_2022",
    "hysteria2",
    "tuic_v5",
}
if not requested_profiles:
    requested_profiles = {"vless_reality", "vless_xhttp", "hysteria2"}
unknown_profiles = requested_profiles - supported_profiles
if unknown_profiles:
    raise RuntimeError("Unsupported Hiddify profiles: " + ",".join(sorted(unknown_profiles)))

settings_by_profile = {
    "vless_reality": {"vless_enable", "reality_enable", "tcp_enable"},
    "vless_tls": {"vless_enable", "tcp_enable"},
    "vless_xhttp": {"vless_enable", "xhttp_enable"},
    "vless_grpc": {"vless_enable", "grpc_enable"},
    "vmess_ws": {"vmess_enable", "ws_enable"},
    "trojan_tls": {"trojan_enable", "tcp_enable"},
    "shadowsocks_2022": {"shadowsocks2022_enable"},
    "hysteria2": {"hysteria_enable"},
    "tuic_v5": {"tuic_enable"},
}
requested_settings = set()
for profile in requested_profiles:
    requested_settings.update(settings_by_profile[profile])

def is_ipv4(value):
    return bool(re.fullmatch(r"(?:\d{1,3}\.){3}\d{1,3}", value or ""))

def is_public_domain(value):
    return (
        bool(re.fullmatch(r"(?=.{1,253}\Z)(?!-)[a-z0-9.-]+(?<!-)\.[a-z]{2,}", value or ""))
        and not is_ipv4(value)
        and "sslip.io" not in value
    )

def local_ipv4s():
    try:
        raw = subprocess.run(["hostname", "-I"], text=True, capture_output=True, timeout=10).stdout
    except Exception:
        return set()
    return {part for part in raw.split() if is_ipv4(part)}

def resolved_ipv4s(value):
    try:
        raw = subprocess.run(["getent", "ahostsv4", value], text=True, capture_output=True, timeout=15).stdout
    except Exception:
        return set()
    return {line.split()[0] for line in raw.splitlines() if line.split() and is_ipv4(line.split()[0])}

def config_key(name):
    try:
        key = ConfigEnum[name]
    except Exception:
        return None
    if key == ConfigEnum.not_found:
        return None
    return key

def bool_value(value):
    return str(value).strip().lower() in {"1", "true", "yes", "on"}

def set_bool(name, value):
    key = config_key(name)
    if key is not None:
        changed = bool_value(hconfig(key)) != bool(value)
        set_hconfig(key, bool(value), commit=False)
        return changed
    return False

def enum_value(value):
    return str(getattr(value, "value", value) or "").split(".")[-1].lower()

def proxy_profile(proxy):
    proto = enum_value(proxy.proto)
    l3 = enum_value(proxy.l3)
    transport = enum_value(proxy.transport)
    cdn = enum_value(proxy.cdn)

    if cdn != "direct":
        return None
    if proto == "vless" and l3 == "reality" and transport == "tcp":
        return "vless_reality"
    if proto == "vless" and l3 == "tls" and transport == "tcp":
        return "vless_tls"
    if proto == "vless" and l3 == "tls" and transport == "xhttp":
        params = proxy.params or {}
        download = params.get("download") or {}
        alpn = str(download.get("alpn") or "").lower()
        return "vless_xhttp" if alpn in {"", "h2"} else None
    if proto == "vless" and l3 == "tls" and transport == "grpc":
        return "vless_grpc"
    if proto == "vmess" and l3 == "tls" and transport == "ws":
        return "vmess_ws"
    if proto == "trojan" and l3 == "tls" and transport == "tcp":
        return "trojan_tls"
    if proto == "ss" and l3 == "custom" and transport == "shadowsocks":
        return "shadowsocks_2022"
    if proto == "hysteria2" and l3 == "tls" and transport == "custom":
        return "hysteria2"
    if proto == "tuic" and l3 == "tls" and transport == "custom":
        return "tuic_v5"
    return None

app = hiddifypanel.create_app(app_mode="cli")
with app.app_context():
    changed = False
    if not is_public_domain(host):
        raise RuntimeError("A valid public domain is required to finalize Hiddify.")
    resolved = resolved_ipv4s(host)
    local = local_ipv4s()
    if not resolved or not resolved.intersection(local):
        print("MOON_HIDDIFY_DOMAIN_NOT_READY=1")
        raise RuntimeError("The configured Hiddify domain does not resolve to this server yet.")
    existing = Domain.by_domain(host)
    needs_domain_update = (
        existing is None
        or existing.mode != DomainType.direct
        or (existing.alias or "") != "MoonGate"
        or bool(existing.grpc)
        or bool(existing.resolve_ip)
        or bool(existing.sub_link_only)
    )
    if needs_domain_update:
        Domain.add_or_update(
            domain=host,
            mode=DomainType.direct,
            alias="MoonGate",
            sub_link_only=False,
            cdn_ip="",
            servernames="",
            grpc=False,
            resolve_ip=False,
            show_domains=[],
            extra_params="{}",
            child_id=0,
            commit=False,
        )
        changed = True
    deleted = Domain.query.filter(
        Domain.child_id == 0,
        Domain.domain.like("%.sslip.io"),
    ).delete(synchronize_session=False)
    if deleted:
        changed = True
    if bool_value(hconfig(ConfigEnum.use_ip_in_config)):
        changed = True
    set_hconfig(ConfigEnum.use_ip_in_config, False, commit=False)

    for name in (
        "v2ray_enable",
        "ssr_enable",
        "vless_enable",
        "vmess_enable",
        "trojan_enable",
        "shadowsocks2022_enable",
        "hysteria_enable",
        "tuic_enable",
        "wireguard_enable",
        "ssh_server_enable",
        "http_proxy_enable",
        "dnstt_enable",
        "naive_enable",
        "mieru_enable",
        "ssfaketls_enable",
        "shadowtls_enable",
        "kcp_enable",
        "reality_enable",
        "tcp_enable",
        "ws_enable",
        "grpc_enable",
        "httpupgrade_enable",
        "xhttp_enable",
        "quic_enable",
        "h2_enable",
        "xtls_enable",
    ):
        changed = set_bool(name, name in requested_settings) or changed

    if bool_value(hconfig(ConfigEnum.first_setup)):
        changed = True
    set_hconfig(ConfigEnum.first_setup, False, commit=False)

    enabled_count = 0
    total_count = 0
    enabled_profiles = set()
    for proxy in Proxy.query.filter(Proxy.child_id == 0).all():
        total_count += 1
        profile = proxy_profile(proxy)
        selected = profile in requested_profiles
        if proxy.enable != selected:
            proxy.enable = selected
            changed = True
        if selected:
            enabled_count += 1
            enabled_profiles.add(profile)

    missing_profiles = requested_profiles - enabled_profiles
    if missing_profiles:
        raise RuntimeError(
            "Hiddify 12.3.3 did not provide proxy rows for: " + ",".join(sorted(missing_profiles))
        )
    if enabled_count == 0:
        raise RuntimeError("Hiddify setup produced no enabled proxy rows.")

    owner = AdminUser.get_super_admin()
    if owner is None:
        raise RuntimeError("Hiddify administrator account was not found.")
    if str(owner.password or "") != admin_password:
        owner.password = admin_password
        changed = True

    db.session.commit()
    try:
        hutils.proxy.get_proxies.invalidate_all()
    except Exception:
        pass

    if str(owner.password or "") != admin_password:
        raise RuntimeError("Hiddify administrator password was not persisted.")
    secret = str(owner.uuid)
    print("MOON_HIDDIFY_ADMIN_CANDIDATE=" + panel_hiddify.get_account_panel_link(owner, host))
    print("MOON_HIDDIFY_ADMIN_SECRET=" + secret)
    print("MOON_HIDDIFY_PASSWORD_REQUIRED=1")
    print("MOON_HIDDIFY_CONFIG_CHANGED=" + ("1" if changed else "0"))
    print("MOON_HIDDIFY_SETUP_FINALIZED=1")
    print("MOON_HIDDIFY_CONFIG_PROFILE=" + ",".join(sorted(requested_profiles)))
    print(f"MOON_HIDDIFY_ENABLED_PROXY_COUNT={enabled_count}/{total_count}")
    password_fingerprint = hashlib.sha256(admin_password.encode()).hexdigest()
    state_material = host + "|" + ",".join(sorted(requested_profiles)) + "|" + password_fingerprint
    print("MOON_HIDDIFY_STATE_SIGNATURE=" + hashlib.sha256(state_material.encode()).hexdigest())
PY_HIDDIFY_ADMIN
        }
        select_admin_url() {
          candidate_file="${'$'}1"
          while IFS= read -r line; do
            case "${'$'}line" in
              MOON_HIDDIFY_ADMIN_CANDIDATE=http*) candidate="${'$'}{line#MOON_HIDDIFY_ADMIN_CANDIDATE=}" ;;
              *) continue ;;
            esac
            code=${'$'}(curl -LsS --max-time 45 \
              -A 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36' \
              -o /tmp/moon-hiddify-admin-verify.html -w '%{http_code}' "${'$'}candidate" || true)
            case "${'$'}code" in
              2*|3*)
                if ! grep -Eqi 'remaining_days|UserView|Traceback|Internal Server Error|Quick[ _-]?Setup' /tmp/moon-hiddify-admin-verify.html; then
                  printf '%s\n' "${'$'}candidate"
                  return 0
                fi
                ;;
            esac
          done < "${'$'}candidate_file"
          return 1
        }

        if installation_exists && ! moon_owned; then
          echo 'An unmanaged Hiddify installation was detected; MoonVPN will not overwrite it.' >&2
          exit 65
        fi
${if (installIfMissing) """
        touch "${'$'}marker"
""" else """
        if ! installation_exists; then
          echo 'Hiddify is not installed; verification cannot create a new installation.' >&2
          exit 67
        fi
        touch "${'$'}marker"
"""}
        stop_stale_installers

${if (installIfMissing) """
        if ! healthy; then
          curl -fsSL \
            https://raw.githubusercontent.com/hiddify/Hiddify-Manager/refs/heads/main/common/download.sh \
            -o /tmp/moon-hiddify-release.sh
          chmod 700 /tmp/moon-hiddify-release.sh
          set +e
          run_official_install
          status=${'$'}?
          set -e
          rm -f /tmp/moon-hiddify-release.sh
          if [ "${'$'}status" -ne 0 ] && ! healthy; then
            tail -n 200 "${'$'}log" >&2 || true
            exit "${'$'}status"
          fi
        fi
""" else """
        if ! healthy; then
          echo 'Hiddify is not running or its public ports are not ready.' >&2
          exit 67
        fi
"""}

        for n in ${'$'}(seq 1 120); do
          healthy && break
          sleep 5
        done
        healthy
        base=${'$'}(find_base)

        admin_output=/var/lib/moonvpn/hiddify-admin-links.log
        build_admin_candidates "${'$'}base" > "${'$'}admin_output"
        chmod 600 "${'$'}admin_output"
        state_signature=${'$'}(grep '^MOON_HIDDIFY_STATE_SIGNATURE=' "${'$'}admin_output" | tail -n 1 | cut -d= -f2- | tr -d '\r' || true)
        printf '%s\n' "${'$'}state_signature" | grep -Eq '^[0-9a-f]{64}${'$'}' || {
          echo 'Hiddify finalization did not produce a valid state signature.' >&2
          exit 70
        }
        applied_signature=${'$'}(cat "${'$'}state_file" 2>/dev/null || true)
        if grep -q '^MOON_HIDDIFY_CONFIG_CHANGED=1${'$'}' "${'$'}admin_output" || \
           [ "${'$'}applied_signature" != "${'$'}state_signature" ]; then
          run_apply_configs "${'$'}base"
          build_admin_candidates "${'$'}base" > "${'$'}admin_output"
          chmod 600 "${'$'}admin_output"
          state_signature=${'$'}(grep '^MOON_HIDDIFY_STATE_SIGNATURE=' "${'$'}admin_output" | tail -n 1 | cut -d= -f2- | tr -d '\r' || true)
          printf '%s\n' "${'$'}state_signature" | grep -Eq '^[0-9a-f]{64}${'$'}' || exit 70
        fi
        sed -E 's/\x1B\][^\x07]*(\x07|\x1B\\)//g; s/\x1B\[[0-9;?]*[ -/]*[@-~]//g' \
          "${'$'}admin_output" > "${'$'}admin_output.clean" || true
        chmod 600 "${'$'}admin_output.clean"
        url=${'$'}(select_admin_url "${'$'}admin_output.clean" || true)
        secret=${'$'}(grep '^MOON_HIDDIFY_ADMIN_SECRET=' "${'$'}admin_output.clean" | tail -n 1 | cut -d= -f2- | tr -d '\r' || true)
        if ! grep -q '^MOON_HIDDIFY_PASSWORD_REQUIRED=1${'$'}' "${'$'}admin_output.clean"; then
          echo 'Hiddify administrator password enforcement could not be verified.' >&2
          exit 69
        fi
        if [ -z "${'$'}url" ]; then
          echo 'Hiddify is running, but no administrator dashboard URL passed verification.' >&2
          grep '^MOON_HIDDIFY_' "${'$'}admin_output.clean" | \
            sed -E 's#https?://[^[:space:]]+#<redacted-url>#g; s#^(MOON_HIDDIFY_ADMIN_SECRET=).*#\1<redacted>#' >&2 || true
          exit 66
        fi
        if ! printf '%s\n' "${'$'}secret" | grep -Eq '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}${'$'}'; then
          echo 'Hiddify is running, but its administrator Secret Code (UUID) could not be read.' >&2
          exit 68
        fi
        rm -f /tmp/moon-hiddify-admin-verify.html
        tmp_url="${'$'}url_file.tmp"
        printf '%s\n' "${'$'}url" > "${'$'}tmp_url"
        chmod 600 "${'$'}tmp_url"
        mv -f "${'$'}tmp_url" "${'$'}url_file"
        tmp_state="${'$'}state_file.tmp"
        printf '%s\n' "${'$'}state_signature" > "${'$'}tmp_state"
        chmod 600 "${'$'}tmp_state"
        mv -f "${'$'}tmp_state" "${'$'}state_file"
        printf 'MOON_PANEL_URL=%s\n' "${'$'}url"
        printf 'MOON_PANEL_SECRET=%s\n' "${'$'}secret"
    """.trimIndent()

    fun restore(archive: String): String = """
        set -eu
        sha256sum -c "$archive.sha256"
        tar -C / -xzf "$archive"
        base=""
        for candidate in /opt/hiddify-manager /opt/hiddify-config /opt/hiddify-server; do
          if [ -d "${'$'}candidate" ]; then base="${'$'}candidate"; break; fi
        done
        test -n "${'$'}base"
        if [ -f "${'$'}base/restart.sh" ]; then bash "${'$'}base/restart.sh"; else
          systemctl restart hiddify-panel
        fi
    """.trimIndent()
}
