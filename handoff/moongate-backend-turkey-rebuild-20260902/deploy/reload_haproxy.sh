#!/bin/sh
set -eu

cat \
  /etc/haproxy/moongate-certs/moongate.fullchain.pem \
  /etc/haproxy/moongate-certs/moongate.key \
  > /etc/haproxy/moongate-certs/moongate.pem.new
chmod 600 /etc/haproxy/moongate-certs/moongate.pem.new
mv /etc/haproxy/moongate-certs/moongate.pem.new \
  /etc/haproxy/moongate-certs/moongate.pem

haproxy -c -f /etc/haproxy/haproxy.cfg
systemctl reload haproxy
