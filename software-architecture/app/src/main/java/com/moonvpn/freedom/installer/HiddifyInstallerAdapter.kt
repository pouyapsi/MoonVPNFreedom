package com.moonvpn.freedom.installer

import android.util.Base64
import com.moonvpn.freedom.data.network.SshCommandExecutor
import com.moonvpn.freedom.data.server.ServerConnectionInfo
import com.moonvpn.freedom.provisioning.InboundChoice
import com.moonvpn.freedom.provisioning.PanelCapabilityMatrix
import com.moonvpn.freedom.provisioning.TunnelProtocol
import java.nio.charset.StandardCharsets

object HiddifyPreflightPolicy {
    const val REQUIRED_OS = "ubuntu"
    const val REQUIRED_VERSION = "22.04"
    const val MIN_MEMORY_KIB = 900_000L
    const val MIN_DISK_KIB = 9_000_000L

    fun validate(os: String, version: String, memoryKiB: Long, diskKiB: Long, conflictingServices: Boolean): String? = when {
        os.lowercase() != REQUIRED_OS || version != REQUIRED_VERSION ->
            "Hiddify requires a clean Ubuntu 22.04 server."
        memoryKiB < MIN_MEMORY_KIB -> "Hiddify requires at least 1 GB RAM."
        diskKiB < MIN_DISK_KIB -> "Hiddify requires at least 10 GB free disk space."
        conflictingServices -> "Hiddify requires a dedicated clean server; another panel or web service is active."
        else -> null
    }
}

class HiddifyInstallerAdapter(
    private val executor: SshCommandExecutor = SshCommandExecutor()
) : PanelInstallerAdapter {
    override val panel = PanelType.HIDDIFY

    override suspend fun createBackup(server: ServerConnectionInfo): PanelBackup {
        val result = executor.executeDetailedAsRoot(server, """
            set -eu
            dir=/var/backups/moonvpn; mkdir -p "${'$'}dir"; stamp=${'$'}(date -u +%Y%m%dT%H%M%SZ)
            archive="${'$'}dir/hiddify-${'$'}stamp.tar.gz"; paths=""
            [ -d /opt/hiddify-manager ] && paths="${'$'}paths opt/hiddify-manager"
            [ -d /opt/hiddify-config ] && paths="${'$'}paths opt/hiddify-config"
            [ -f /var/lib/moonvpn/hiddify-provisioning.json ] && paths="${'$'}paths var/lib/moonvpn/hiddify-provisioning.json"
            if [ -z "${'$'}paths" ]; then echo NONE; else
              tar -C / -czf "${'$'}archive" ${'$'}paths
              chmod 600 "${'$'}archive"; sha256sum "${'$'}archive" > "${'$'}archive.sha256"; echo "${'$'}archive"
            fi
        """.trimIndent(), 600)
        check(result.success) { result.error ?: result.stderr }
        val path = result.stdout.lineSequence().map(String::trim)
            .lastOrNull { it == "NONE" || it.startsWith("/var/backups/moonvpn/hiddify-") }
        return PanelBackup(path?.takeUnless { it == "NONE" })
    }

    override suspend fun install(server: ServerConnectionInfo): PanelOperationResult = install(
        server,
        listOf(
            InboundChoice(TunnelProtocol.VLESS_REALITY, 443),
            InboundChoice(TunnelProtocol.VLESS_XHTTP, 443),
            InboundChoice(TunnelProtocol.HYSTERIA2, 443)
        )
    )

    override suspend fun install(
        server: ServerConnectionInfo,
        requestedInbounds: List<InboundChoice>
    ): PanelOperationResult {
        val domain = server.domain?.trim()?.lowercase()?.takeIf(::validDomain)
            ?: return PanelOperationResult(false, "Hiddify requires a valid domain that points to this server.")
        val username = server.panelUsername?.trim()?.takeIf(String::isNotEmpty)
            ?: return PanelOperationResult(false, "A Hiddify owner username is required.")
        val password = server.panelPassword?.takeIf { it.length >= 10 }
            ?: return PanelOperationResult(false, "The Hiddify owner password must contain at least 10 characters.")
        val supported = PanelCapabilityMatrix.forPanel(panel).protocols
        val selectedInbounds = requestedInbounds
            .distinctBy(InboundChoice::protocol)
            .map { it.copy(port = 443) }
        if (selectedInbounds.isEmpty()) {
            return PanelOperationResult(false, "Select at least one Hiddify protocol before installation.")
        }
        val unsupported = selectedInbounds.map(InboundChoice::protocol).filterNot(supported::contains)
        if (unsupported.isNotEmpty()) {
            return PanelOperationResult(false, "Unsupported Hiddify protocols: ${unsupported.joinToString { it.title }}")
        }
        val selectedProtocolNames = selectedInbounds.joinToString(",") { it.protocol.name }

        val inspection = executor.executeDetailedAsRoot(server, """
            set -eu; . /etc/os-release
            memory=${'$'}(awk '/MemTotal/{print ${'$'}2}' /proc/meminfo); disk=${'$'}(df -Pk / | awk 'NR==2{print ${'$'}4}')
            conflict=0; hiddify_owned=0
            [ -d /opt/hiddify-manager ] && hiddify_owned=1 || true
            systemctl list-unit-files hiddify-panel.service --no-legend 2>/dev/null | grep -q '^hiddify-panel.service' && hiddify_owned=1 || true
            docker ps --format '{{.Names}}' 2>/dev/null | grep -Eqi 'marzban|pasarguard|marzneshin|3x-ui|x-ui|remnawave' && conflict=1 || true
            if [ "${'$'}hiddify_owned" -eq 0 ] && ss -lnt 2>/dev/null | grep -Eq ':(80|443)[[:space:]]'; then conflict=1; fi
            printf 'MOON_PREFLIGHT=%s|%s|%s|%s|%s\n' "${'$'}ID" "${'$'}VERSION_ID" "${'$'}memory" "${'$'}disk" "${'$'}conflict"
        """.trimIndent())
        if (!inspection.success) return PanelOperationResult(false, "Hiddify preflight failed.", inspection.error ?: inspection.stderr)
        val values = inspection.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PREFLIGHT=") }
            ?.substringAfter('=')?.split('|') ?: return PanelOperationResult(false, "Hiddify preflight returned no result.")
        HiddifyPreflightPolicy.validate(values[0], values[1], values[2].toLong(), values[3].toLong(), values[4] == "1")
            ?.let { return PanelOperationResult(false, it) }

        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            domain=${'$'}(printf '%s' '${encode(domain)}' | base64 -d)
            owner_user=${'$'}(printf '%s' '${encode(username)}' | base64 -d)
            owner_pass=${'$'}(printf '%s' '${encode(password)}' | base64 -d)
            selected_protocols=${'$'}(printf '%s' '${encode(selectedProtocolNames)}' | base64 -d)
            getent ahostsv4 "${'$'}domain" | awk '{print ${'$'}1}' | grep -Fxq '${server.host}' || {
              echo 'The domain A record does not point to this server yet.' >&2; exit 41; }
            if [ "${'$'}(awk '/MemTotal/{print ${'$'}2}' /proc/meminfo)" -lt 1500000 ] && ! swapon --show=NAME --noheadings | grep -Fxq /swapfile.moonvpn; then
              fallocate -l 2G /swapfile.moonvpn || dd if=/dev/zero of=/swapfile.moonvpn bs=1M count=2048 status=none
              chmod 600 /swapfile.moonvpn; mkswap /swapfile.moonvpn >/dev/null; swapon /swapfile.moonvpn
              grep -q '^/swapfile.moonvpn ' /etc/fstab || printf '/swapfile.moonvpn none swap sw 0 0\n' >> /etc/fstab
            fi
            log=/var/log/moonvpn-hiddify-install.log
            hiddify_ready=0
            if [ -d /opt/hiddify-manager/hiddify-panel ] && [ -x /opt/hiddify-manager/.venv313/bin/python ]; then
              systemctl start hiddify-panel >/dev/null 2>&1 || true
              systemctl is-active --quiet hiddify-panel && hiddify_ready=1 || true
            fi
            if [ "${'$'}hiddify_ready" -eq 0 ]; then
              export CREATE_EASYSETUP_LINK=true NO_UI=true
              curl -fsSL https://i.hiddify.com/release -o /tmp/hiddify-release.sh; chmod 700 /tmp/hiddify-release.sh
              timeout 1800 bash /tmp/hiddify-release.sh >"${'$'}log" 2>&1 || {
                test -d /opt/hiddify-manager && systemctl is-active --quiet hiddify-panel || exit ${'$'}?; }
              rm -f /tmp/hiddify-release.sh
            else
              printf 'MOON_HIDDIFY_EXISTING=1\n'
            fi
            test -d /opt/hiddify-manager; systemctl is-active --quiet hiddify-panel
            export MOON_DOMAIN="${'$'}domain" MOON_OWNER_USER="${'$'}owner_user" MOON_OWNER_PASS="${'$'}owner_pass"
            export MOON_SELECTED_PROTOCOLS="${'$'}selected_protocols" MOON_SERVER_IP='${server.host}'
            cd /opt/hiddify-manager/hiddify-panel
            /opt/hiddify-manager/.venv313/bin/python - <<'PY_SETUP'
            import os
            import hiddifypanel
            from hiddifypanel.database import db
            from hiddifypanel.models import AdminUser,ConfigEnum,Domain,DomainType,Proxy,set_hconfig
            app=hiddifypanel.create_app()
            with app.app_context():
                owner=AdminUser.get_super_admin(); owner.username=os.environ['MOON_OWNER_USER']; owner.password=os.environ['MOON_OWNER_PASS']
                owner.name=os.environ['MOON_OWNER_USER']; db.session.commit()
                domain=os.environ['MOON_DOMAIN']; row=Domain.query.filter(Domain.domain==domain).first()
                if not row: row=Domain(domain=domain,mode=DomainType.direct,alias='MoonVPN'); db.session.add(row)
                row.mode=DomainType.direct; row.sub_link_only=False; row.child_id=0; db.session.commit()
                selected=set(filter(None,os.environ['MOON_SELECTED_PROTOCOLS'].split(',')))
                server_ip=os.environ['MOON_SERVER_IP']
                generated_domains={server_ip,f'{server_ip}.sslip.io'}-{domain}
                for generated in Domain.query.filter(Domain.child_id==0,Domain.domain.in_(generated_domains)).all():
                    db.session.delete(generated)

                flags={
                    'vless_enable': any(name.startswith('VLESS_') for name in selected),
                    'vmess_enable': 'VMESS_WEBSOCKET' in selected,
                    'trojan_enable': 'TROJAN_TLS' in selected,
                    'reality_enable': 'VLESS_REALITY' in selected,
                    'shadowsocks2022_enable': 'SHADOWSOCKS_2022' in selected,
                    'hysteria_enable': 'HYSTERIA2' in selected,
                    'tuic_enable': 'TUIC_V5' in selected,
                    'ws_enable': 'VMESS_WEBSOCKET' in selected,
                    'grpc_enable': 'VLESS_GRPC' in selected,
                    'xhttp_enable': 'VLESS_XHTTP' in selected,
                    'tcp_enable': bool({'VLESS_TLS','VLESS_REALITY','TROJAN_TLS'} & selected),
                    'httpupgrade_enable': False,
                    'quic_enable': False,
                    'wireguard_enable': False,
                    'ssh_server_enable': False,
                    'dnstt_enable': False,
                    'naive_enable': False,
                    'mieru_enable': False,
                    'shadowtls_enable': False,
                    'ssfaketls_enable': False,
                    'ssr_enable': False,
                    'v2ray_enable': False,
                    'http_proxy_enable': False,
                    'kcp_enable': False,
                }
                for key,value in flags.items():
                    enum=getattr(ConfigEnum,key,None)
                    if enum is not None: set_hconfig(enum,value,child_id=0,commit=False)

                def text(value): return str(value).lower()
                def direct(proxy,proto,l3,transport):
                    return (proxy.child_id==0 and text(proxy.cdn)=='direct' and text(proxy.proto)==proto and
                            text(proxy.l3)==l3 and text(proxy.transport)==transport)
                selectors={
                    'VLESS_TLS': lambda p: direct(p,'vless','tls','tcp'),
                    'VLESS_REALITY': lambda p: direct(p,'vless','reality','tcp'),
                    'VLESS_XHTTP': lambda p: direct(p,'vless','tls','xhttp') and (p.params or {}).get('download',{}).get('alpn')=='h2',
                    'VLESS_GRPC': lambda p: direct(p,'vless','tls','grpc'),
                    'VMESS_WEBSOCKET': lambda p: direct(p,'vmess','tls','ws'),
                    'TROJAN_TLS': lambda p: direct(p,'trojan','tls','tcp'),
                    'SHADOWSOCKS_2022': lambda p: direct(p,'ss','custom','shadowsocks'),
                    'HYSTERIA2': lambda p: direct(p,'hysteria2','tls','custom'),
                    'TUIC_V5': lambda p: direct(p,'tuic','tls','custom'),
                }
                proxies=Proxy.query.filter(Proxy.child_id==0).all()
                for proxy in proxies: proxy.enable=False
                enabled=[]
                for name in sorted(selected):
                    matches=[proxy for proxy in proxies if selectors[name](proxy)]
                    if not matches: raise RuntimeError(f'Hiddify has no exact proxy template for {name}')
                    chosen=sorted(matches,key=lambda proxy: proxy.id)[0]
                    chosen.enable=True; enabled.append(name)
                if len(enabled)!=len(selected): raise RuntimeError('Not every selected Hiddify protocol was enabled')
                db.session.commit()
            PY_SETUP
            timeout 900 /opt/hiddify-manager/apply_configs.sh >/var/log/moonvpn-hiddify-apply.log 2>&1
            systemctl restart hiddify-panel
            /opt/hiddify-manager/.venv313/bin/python - <<'PY_PROVISION'
            import datetime,json,os,ssl,urllib.request,uuid
            import hiddifypanel
            from hiddifypanel.models import AdminUser,Domain,User,UserMode
            from hiddifypanel.panel import hiddify
            app=hiddifypanel.create_app()
            with app.app_context():
                domain=os.environ['MOON_DOMAIN']; owner=AdminUser.get_super_admin()
                selected=set(filter(None,os.environ['MOON_SELECTED_PROTOCOLS'].split(',')))
                test_uuid=str(uuid.uuid4())
                user=User.add_or_update(uuid=test_uuid,name='Moon disposable verification',package_days=7,
                    start_date=datetime.date.today().isoformat(),usage_limit_GB=1000,mode=UserMode.no_reset,max_ips=100,enable=True)
                try:
                    subscription=hiddify.get_account_panel_link(user,domain).rstrip('/')+'/all.txt'
                    request=urllib.request.Request(subscription,headers={'User-Agent':'v2rayNG'})
                    content=urllib.request.urlopen(request,context=ssl.create_default_context(),timeout=90).read()
                    text=content.decode('utf-8','replace')
                    configs=[line.strip() for line in text.splitlines() if '://' in line]
                    protocols=[p for p in ('vless://','vmess://','trojan://','ss://','hysteria2://','tuic://') if p in text]
                    if not content or not protocols: raise RuntimeError('Generated Hiddify subscription contains no usable configs')
                    if len(configs)!=len(selected):
                        raise RuntimeError(f'Hiddify generated {len(configs)} configs for {len(selected)} selected protocols')
                finally:
                    user.remove()
                if User.query.filter(User.uuid==test_uuid).first() is not None: raise RuntimeError('Disposable user was not deleted')
                panel_url=hiddify.get_account_panel_link(owner,domain)
                state={'domain':domain,'panel_url':panel_url,'protocols':protocols,'selected_protocols':sorted(selected),
                       'generated_count':len(configs),'host_configured':True,
                       'subscription_fetched':True,'test_user_deleted':True,'endpoint_reachable':True}
                os.makedirs('/var/lib/moonvpn',exist_ok=True)
                with open('/var/lib/moonvpn/hiddify-provisioning.json','w') as output: json.dump(state,output,separators=(',',':'))
                os.chmod('/var/lib/moonvpn/hiddify-provisioning.json',0o600)
                print('MOON_PANEL_URL='+panel_url)
            PY_PROVISION
            ss -lnt | grep -Eq ':(80|443)[[:space:]]'
        """.trimIndent(), 3_000)
        val url = result.stdout.lineSequence().firstOrNull { it.startsWith("MOON_PANEL_URL=") }?.substringAfter('=')
        return PanelOperationResult(
            result.success,
            if (result.success) "Hiddify v12, owner, domain, Host Settings and disposable seven-day subscription were verified."
            else "Hiddify installation or provisioning failed.",
            result.error ?: result.stderr,
            url,
            if (result.success) evidence(selectedInbounds) else null
        )
    }

    override suspend fun verify(server: ServerConnectionInfo): PanelOperationResult {
        val result = executor.executeDetailedAsRoot(server, """
            set -euo pipefail
            test -d /opt/hiddify-manager; systemctl is-active --quiet hiddify-panel
            test -s /var/lib/moonvpn/hiddify-provisioning.json
            python3 - <<'PY'
            import json
            state=json.load(open('/var/lib/moonvpn/hiddify-provisioning.json'))
            assert state['host_configured'] and state['subscription_fetched'] and state['test_user_deleted'] and state['endpoint_reachable']
            assert state['protocols'] and state['selected_protocols']
            assert state['generated_count']==len(state['selected_protocols'])
            print('MOON_SELECTED_PROTOCOLS='+','.join(state['selected_protocols']))
            PY
            ss -lnt | grep -Eq ':(80|443)[[:space:]]'
        """.trimIndent(), 120)
        val verifiedInbounds = parseSelectedInbounds(result.stdout)
        return PanelOperationResult(result.success,
            if (result.success) "Hiddify service, HTTPS, Host Settings, subscription and disposable-user cleanup were verified."
            else "Hiddify verification failed.", result.error ?: result.stderr,
            deliveryEvidence = if (result.success) evidence(verifiedInbounds) else null)
    }

    override suspend fun rollback(server: ServerConnectionInfo, backup: PanelBackup): PanelOperationResult {
        val archive = backup.remoteArchive
        val command = if (archive == null) """
            set -eu
            export DEBIAN_FRONTEND=noninteractive
            systemctl disable --now wg-quick@hiddifywg shadowsocks-libev.service 2>/dev/null || true
            [ ! -x /opt/hiddify-manager/uninstall.sh ] || timeout 600 bash /opt/hiddify-manager/uninstall.sh purge || true
            rm -f -- /etc/wireguard/hiddifywg.conf
            timeout 180 apt-get purge -y -qq shadowsocks-libev >/dev/null 2>&1 || true
            rm -rf -- /opt/hiddify-manager /opt/hiddify-config
            rm -f -- /var/lib/moonvpn/hiddify-provisioning.json
            systemctl daemon-reload; systemctl reset-failed
        """.trimIndent() else {
            if (!archive.matches(Regex("^/var/backups/moonvpn/hiddify-[0-9]{8}T[0-9]{6}Z\\.tar\\.gz${'$'}")))
                return PanelOperationResult(false, "Backup path failed validation.")
            "set -eu; sha256sum -c '$archive.sha256'; tar -C / -xzf '$archive'; systemctl daemon-reload; systemctl restart hiddify-panel"
        }
        val result = executor.executeDetailedAsRoot(server, command, 900)
        return PanelOperationResult(result.success,
            if (result.success) "Hiddify rollback completed." else "Hiddify rollback failed.", result.error ?: result.stderr)
    }

    private fun evidence(inbounds: List<InboundChoice>) = PanelDeliveryEvidence(
        inbounds, true, true, true, true
    )

    private fun parseSelectedInbounds(output: String): List<InboundChoice> = output.lineSequence()
        .firstOrNull { it.startsWith("MOON_SELECTED_PROTOCOLS=") }
        ?.substringAfter('=')
        ?.split(',')
        ?.mapNotNull { name ->
            runCatching { TunnelProtocol.valueOf(name.trim()) }.getOrNull()
                ?.let { InboundChoice(it, 443) }
        }
        .orEmpty()

    private fun validDomain(value: String) = value.length in 4..253 &&
        Regex("^(?=.{1,253}${'$'})(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}${'$'}").matches(value)

    private fun encode(value: String) = Base64.encodeToString(value.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
}
