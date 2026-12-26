#!/usr/bin/env bash
# Offline test of config/clip_fronttouch.sh (K55) on a fake /sys/class/input with fake getprop/setprop.
#   provision/factory/test_fronttouch.sh        uses mksh (Android's shell) if there is one, else sh
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
SH_=$(command -v mksh || command -v sh)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
mkdir -p "$T/bin" "$T/props"
printf '#!/bin/sh\ncat "%s/props/$1" 2>/dev/null || echo\n' "$T" >"$T/bin/getprop"
# HOOK runs once after the first state report: a setting that changes while the script is running
printf '#!/bin/sh\nprintf "%%s\\n" "$2" >"%s/props/$1"\nif [ "$1" = clip.fronttouch.state ] && [ -f "%s/hook" ]; then mv "%s/hook" "%s/hook.run"; sh "%s/hook.run"; fi\n' "$T" "$T" "$T" "$T" "$T" >"$T/bin/setprop"
chmod +x "$T/bin/"*
n=0
prop() { cat "$T/props/$1" 2>/dev/null || true; }
reset() { rm -rf "$T/in" "$T/props"/* "$T"/hook*; mkdir -p "$T/in"
  dev input0 mtk-pmic-keys event0; dev input3 mtk-tpd event3; dev input10 mtk-tpd-sub event7; }
dev() { mkdir -p "$T/in/$1/$3"; echo "$2" >"$T/in/$1/name"; echo 0 >"$T/in/$1/inhibited"; }
run() { CLIP_INPUT_DIR=$T/in PATH=$T/bin:$PATH "$SH_" "$HERE/config/clip_fronttouch.sh"; }
want() { # want TEXT STATE EVENT PANEL-INHIBITED
  local got; got="$(prop clip.fronttouch.state) $(prop clip.fronttouch.event) $(cat "$T/in/input10/inhibited" 2>/dev/null || echo -)"
  [ "$got" = "$2 $3 $4" ] || { echo "FAIL $1: got '$got', want '$2 $3 $4'"; exit 1; }
  [ "$(cat "$T/in/input0/inhibited" "$T/in/input3/inhibited" | tr -d '\n')" = 00 ] || { echo "FAIL $1: another input device was changed"; exit 1; }
  n=$((n + 1)); }
set_() { echo "$2" >"$T/props/$1"; }

reset; run; want "never set: on" on event7 0
set_ persist.clip.fronttouch 0; run; want "off" off event7 1
run; want "off again (a reboot, same setting)" off event7 1
echo 0 >"$T/in/input10/inhibited"; run; want "after a reboot the kernel starts at on" off event7 1
set_ clip.fronttouch.force 1; run; want "touch test while off" on event7 0
set_ clip.fronttouch.force 0; run; want "touch test over: off again" off event7 1
set_ persist.clip.fronttouch 1; run; want "on" on event7 0
reset; echo "echo 0 >$T/props/persist.clip.fronttouch" >"$T/hook"; run; want "changed while running" off event7 1
reset; rm -r "$T/in/input10"; run; want "no such panel" missing none -
reset; rm "$T/in/input10/inhibited"; mkdir "$T/in/input10/inhibited"; set_ persist.clip.fronttouch 0; run
[ "$(prop clip.fronttouch.state)" = error ] || { echo "FAIL kernel refuses: $(prop clip.fronttouch.state)"; exit 1; }; n=$((n + 1))
echo "clip_fronttouch.sh: $n checks OK ($SH_)"
