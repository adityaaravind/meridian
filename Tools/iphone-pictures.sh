#!/usr/bin/env bash
# Opens the simulator build once per line of Tools/iphone-pictures.txt and takes a picture.
# Usage: Tools/iphone-pictures.sh <derived data> <output folder>
set -euo pipefail
APP=$(find "$1/Build/Products/Debug-iphonesimulator" -maxdepth 1 -name '*.app' | head -1)
OUT=$2; mkdir -p "$OUT"
ID=$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$APP/Info.plist")
PHONE=$(xcrun simctl list devices available | grep -E '^ +iPhone 17 Pro \(' | head -1 | grep -oE '[0-9A-F-]{36}')
xcrun simctl boot "$PHONE"
xcrun simctl bootstatus "$PHONE" -b >/dev/null
xcrun simctl ui "$PHONE" appearance dark
xcrun simctl status_bar "$PHONE" override --time 9:41 --batteryState charged --batteryLevel 100 --cellularBars 4 --wifiBars 3
xcrun simctl install "$PHONE" "$APP"
# The first start writes the sample data; the pictures come after it.
xcrun simctl launch "$PHONE" "$ID" --demo-seed >/dev/null
sleep 45
while IFS='|' read -r name wait args; do
  [ -n "$name" ] || continue
  xcrun simctl terminate "$PHONE" "$ID" 2>/dev/null || true
  # shellcheck disable=SC2086
  xcrun simctl launch "$PHONE" "$ID" --demo-seed $args >/dev/null || { echo "$name did not start"; continue; }
  sleep "$wait"
  xcrun simctl io "$PHONE" screenshot --type=jpeg "$OUT/$name.jpg" >/dev/null 2>&1
done < Tools/iphone-pictures.txt
# A crash leaves a report.
cp ~/Library/Logs/DiagnosticReports/*.ips "$OUT/" 2>/dev/null || true
ls -la "$OUT"
