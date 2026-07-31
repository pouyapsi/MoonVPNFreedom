#!/bin/sh
set -eu

cat \
  /etc/haproxy/moonvpn-certs/moonvpnmanager.fullchain.pem \
  /etc/haproxy/moonvpn-certs/moonvpnmanager.key \
  > /etc/haproxy/moonvpn-certs/moonvpnmanager.pem.new
chmod 600 /etc/haproxy/moonvpn-certs/moonvpnmanager.pem.new
mv /etc/haproxy/moonvpn-certs/moonvpnmanager.pem.new \
  /etc/haproxy/moonvpn-certs/moonvpnmanager.pem

haproxy -c -f /etc/haproxy/haproxy.cfg
systemctl reload haproxy
