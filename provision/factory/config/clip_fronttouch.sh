#!/system/bin/sh
# /system/etc/clip_fronttouch.sh -- turns the front (customer) screen's touch on or off (K55).
# Run by clip_fronttouch.rc as u:r:clip_fronttouch:s0, at boot and whenever one of the first two changes:
#   persist.clip.fronttouch   0 = off, anything else = on. Survives a reboot; a wipe puts it back to on.
#   clip.fronttouch.force     1 = on for now, whatever the setting says (POS Test's touch test)
# Writes back what it found:
#   clip.fronttouch.state     on | off | missing (no such device) | error (the kernel refused)
#   clip.fronttouch.event     the panel's event node, e.g. event4 (its number may change; its name does not)
# The switch is the kernel's own "inhibited" attribute of an input device: the input core drops the events.
NAME=mtk-tpd-sub
wanted() {                                         # the value for "inhibited"
  if [ "$(getprop persist.clip.fronttouch)" = 0 ] && [ "$(getprop clip.fronttouch.force)" != 1 ]; then echo 1; else echo 0; fi
}

dev=
for d in ${CLIP_INPUT_DIR:-/sys/class/input}/input*; do
  n=
  read -r n <"$d/name"
  if [ "$n" = "$NAME" ]; then dev=$d; break; fi
done 2>/dev/null
if [ -z "$dev" ]; then
  setprop clip.fronttouch.event none
  setprop clip.fronttouch.state missing
  exit 0
fi
for e in "$dev"/event*; do setprop clip.fronttouch.event "${e##*/}"; done

want=$(wanted)
for i in 1 2 3 4 5; do                             # again if the setting changed meanwhile
  now=
  read -r now 2>/dev/null <"$dev/inhibited"
  if [ "$now" != "$want" ]; then
    echo "$want" 2>/dev/null >"$dev/inhibited"
    now=
    read -r now 2>/dev/null <"$dev/inhibited"
  fi
  if [ "$now" != "$want" ]; then setprop clip.fronttouch.state error
  elif [ "$now" = 1 ]; then setprop clip.fronttouch.state off
  else setprop clip.fronttouch.state on; fi
  next=$(wanted)
  [ "$next" = "$want" ] && break
  want=$next
done
