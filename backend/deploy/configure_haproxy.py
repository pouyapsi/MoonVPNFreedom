from pathlib import Path

DOMAIN = "moonvpnmanager.digshop.org"
CONFIG = Path("/etc/haproxy/haproxy.cfg")

text = CONFIG.read_text()
if "fe_moonvpn_tls_local" in text or "be_moonvpn_tls" in text:
    raise SystemExit("MoonVPN TLS route already exists; refusing duplicate edit.")

old_http = (
    f"    acl moonvpn_api_host hdr(host) -i {DOMAIN}\n"
    "    use_backend be_moonvpn_http if moonvpn_api_host\n"
)
new_http = (
    f"    acl moonvpn_api_host hdr(host) -i {DOMAIN}\n"
    "    acl moonvpn_acme path_beg /.well-known/acme-challenge/\n"
    "    http-request redirect scheme https code 308 if moonvpn_api_host !moonvpn_acme\n"
    "    use_backend be_moonvpn_http if moonvpn_api_host moonvpn_acme\n"
)
if old_http not in text:
    raise SystemExit("Expected MoonVPN HTTP ACL not found; no edit made.")
text = text.replace(old_http, new_http, 1)

old_tls = "frontend fe_443\n    bind *:443\n"
new_tls = (
    "frontend fe_443\n"
    "    bind *:443\n"
    "    mode tcp\n"
    "    tcp-request inspect-delay 5s\n"
    "    tcp-request content accept if { req_ssl_hello_type 1 }\n"
    f"    acl moonvpn_api_sni req.ssl_sni -i {DOMAIN}\n"
    "    use_backend be_moonvpn_tls if moonvpn_api_sni\n"
)
if old_tls not in text:
    raise SystemExit("Expected fe_443 structure not found; no edit made.")
text = text.replace(old_tls, new_tls, 1)

text += """
# MoonVPN API: SNI-selected TLS termination on loopback.
backend be_moonvpn_tls
    mode tcp
    server moonvpn_tls_local 127.0.0.1:9443 check

frontend fe_moonvpn_tls_local
    bind 127.0.0.1:9443 ssl crt /etc/haproxy/moonvpn-certs/moonvpnmanager.pem alpn h2,http/1.1
    mode http
    option forwardfor
    http-request set-header X-Forwarded-Proto https
    http-response set-header Strict-Transport-Security "max-age=31536000"
    http-response set-header X-Content-Type-Options "nosniff"
    default_backend be_moonvpn_http
"""

CONFIG.write_text(text)
