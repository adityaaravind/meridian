#!/usr/bin/env bash
# Looks at every page of the demo app for text that is cut off, overlaps, or leaves its card.
#
#   Tools/layout_check.sh [pages]          e.g. Tools/layout_check.sh today,sleep
#   LOCALE=de FONT=1.3 Tools/layout_check.sh
#
# Needs a running emulator or a phone, and the demo debug build on it (./gradlew :app:installDemoDebug).
# The font size of the device and the language of the demo app are put back afterwards.
set -euo pipefail
APP=io.github.adityaaravind.meridian.demo.debug
adb="${ADB:-adb}"
old_font=$($adb shell settings get system font_scale | tr -d '\r')
[ "$old_font" = null ] && old_font=1.0
restore() {
  $adb shell settings put system font_scale "$old_font"
  $adb shell cmd locale set-app-locales $APP --locales '' >/dev/null 2>&1 || true
}
trap restore EXIT
$adb shell settings put system font_scale "${FONT:-$old_font}"
$adb shell cmd locale set-app-locales $APP --locales "${LOCALE:-}" >/dev/null 2>&1 || true
$adb shell am force-stop $APP
$adb logcat -c
$adb shell am start -n $APP/com.noop.ui.PreviewActivity --es check "${1:-all}" >/dev/null
for _ in $(seq 1 150); do
  log=$($adb logcat -d -s LayoutCheck:* | sed -n 's/.*LayoutCheck: //p' | tr -d '\r')
  if grep -q '^done' <<<"$log"; then
    grep -v 'looked at' <<<"$log"
    grep -q '^done, 0 faults' <<<"$log" && exit 0 || exit 1
  fi
  sleep 2
done
echo "It did not finish. The last lines:"; tail -3 <<<"$log"; exit 2
