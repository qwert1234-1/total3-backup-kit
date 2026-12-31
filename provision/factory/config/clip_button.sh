#!/system/bin/sh
# /system/etc/clip_button.sh -- run by /system/etc/init/clip_button.rc (uid shell, u:r:shell:s0) after
# boot_completed. Turns the Side button accessibility service on, once per userdata: the marker
# clip_button_default_set in the secure settings says it has been done. Services already on stay on.
# A failure leaves no marker, so the next boot tries again.
SVC=com.clip.button/com.clip.button.ButtonService
K=enabled_accessibility_services
MARK=clip_button_default_set
T=clip_button

mark=$(settings get secure $MARK 2>/dev/null) || { log -p e -t $T "settings does not answer; next boot tries again"; exit 1; }
[ "$mark" = 1 ] && exit 0
cur=$(settings get secure $K 2>/dev/null) || { log -p e -t $T "cannot read $K; next boot tries again"; exit 1; }
rest=$(echo "$cur" | tr ":" "\n" | grep -v -e "^com.clip.button/" -e "^null$" -e "^$" | tr "\n" ":")
settings put secure $K "${rest}${SVC}" && settings put secure accessibility_enabled 1 && settings put secure $MARK 1 \
    || { log -p e -t $T "could not turn the side button service on; next boot tries again"; exit 1; }
log -p i -t $T "side button service turned on (first boot on this data): $(settings get secure $K)"
