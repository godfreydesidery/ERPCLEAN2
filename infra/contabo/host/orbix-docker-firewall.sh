#!/bin/sh
# Blocks Docker-published ports that must not be reachable from the internet.
# Docker bypasses ufw, so the rules live in DOCKER-USER (which Docker never flushes).
# Matching on the ORIGINAL destination port (conntrack) because DOCKER-USER sees packets
# after DNAT, when the port is already the container's.
# Idempotent: rebuilds its own chain each run. Applied at boot by orbix-docker-firewall.service.
set -eu

PUBLIC_IF=eth0
BLOCKED_TCP_PORTS="8000 6001 6002 8080"
CHAIN=ORBIX-BLOCK

for ipt in iptables ip6tables; do
  $ipt -N DOCKER-USER 2>/dev/null || true
  $ipt -N "$CHAIN" 2>/dev/null || true
  $ipt -F "$CHAIN"
  for p in $BLOCKED_TCP_PORTS; do
    $ipt -A "$CHAIN" -i "$PUBLIC_IF" -p tcp -m conntrack --ctorigdstport "$p" --ctdir ORIGINAL -j DROP
  done
  $ipt -A "$CHAIN" -j RETURN
  $ipt -C DOCKER-USER -j "$CHAIN" 2>/dev/null || $ipt -I DOCKER-USER 1 -j "$CHAIN"
done
echo "orbix-docker-firewall: blocked tcp $BLOCKED_TCP_PORTS on $PUBLIC_IF (v4+v6)"
