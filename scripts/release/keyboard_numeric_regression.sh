#!/system/bin/sh
# H730 main display, 1920x1280, Settings Search empty and focused, KBoard active.
# Run via an explicitly selected ADB serial. Start in English half or default-position
# Chinese floating QWERTY as indicated. This test never submits or clears the field.
set -eu
mode=${1:?half-fast, float-left, or float-fast}
rounds=${2:-1}
case "$mode" in half-fast|float-left|float-fast) ;; *) exit 2 ;; esac
case "$rounds" in *[!0-9]*|'') exit 2 ;; esac
[ "$rounds" -ge 1 ] && [ "$rounds" -le 25 ] || exit 2
pid=$(pidof com.newlink.kemi.kboard)
[ "$(wm size | tail -1 | awk '{print $NF}')" = 1920x1280 ] || exit 3
guard() {
    [ "$(pidof com.newlink.kemi.kboard)" = "$pid" ] &&
    [ "$(settings get secure default_input_method)" = com.newlink.kemi.kboard/org.fcitx.fcitx5.android.input.FcitxInputMethodService ] &&
    dumpsys window | grep -q 'mCurrentFocus=.*com.android.settings.intelligence/.*SearchActivity' &&
    dumpsys input_method | grep -q 'mInputShown=true'
}
guard || exit 4
tmp=$(mktemp -d /data/local/tmp/kb-numeric.XXXXXX)
trap 'rm -f "$tmp/view.xml"; rmdir "$tmp"' EXIT
field() {
    uiautomator dump "$tmp/view.xml" >/dev/null || return 1
    sed 's/</\n</g' "$tmp/view.xml" | sed -n 's/.*text="\([^"]*\)" resource-id="android:id\/search_src_text".*/field:\1/p'
}
case "$(field)" in 'field:'|'field:搜索…'|'field:搜索...'|'field:Search…'|'field:Search...') ;; *) exit 5 ;; esac
tap() { cmd input -d 0 tap "$1" "$2"; }
prefix=
suffix=
i=0
while [ "$i" -lt "$rounds" ]; do
    guard || exit 6
    i=$((i + 1))
    if [ "$mode" = half-fast ]; then
        tap 75 1094; sleep 0.26
        tap 139 977; sleep 0.26
        tap 591 1114; sleep 0.26
        # No waits: bracket pair -> 123 -> 1 -> return, not emoji.
        tap 96 702
        tap 77 1103
        tap 96 702
        tap 175 1116
    else
        # Match the original failing swipe durations and inter-action delays.
        if [ "$mode" = float-left ]; then gap=0.195; else gap=0.26; fi
        tap 1146 1024; sleep "$gap"
        tap 418 896; sleep "$gap"
        cmd input -d 0 swipe 1431 1024 623 1024 235
        sleep "$gap"
        if [ "$mode" = float-left ]; then
            cmd input -d 0 swipe 623 1024 1431 1024 240
        else
            cmd input -d 0 swipe 1193 1024 1515 1024 105
        fi
        sleep "$gap"
        tap 841 1024; sleep "$gap"
        tap 395 646; sleep "$gap"
        tap 1146 1024; sleep "$gap"
        tap 395 646; sleep "$gap"
        tap 448 1024; sleep "$gap"
    fi
    prefix="${prefix}【1"
    suffix="${suffix}】"
    if [ "$i" -eq 1 ] || [ "$((i % 5))" -eq 0 ] || [ "$i" -eq "$rounds" ]; then
        guard || exit 7
        [ "$(field)" = "field:$prefix$suffix" ] || { echo "FAIL $mode $i"; exit 8; }
        echo "OK $mode $i $prefix$suffix"
    fi
done
