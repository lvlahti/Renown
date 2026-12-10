#!/usr/bin/env bash
set -euo pipefail

APP_APK=$(ls dist-apks/*-x86_64-debug.apk | head -n 1)
TEST_APK=$(ls dist-androidtest/*.apk | head -n 1)
echo "Installing $APP_APK and $TEST_APK"
adb shell wm dismiss-keyguard
adb install -g "$APP_APK"
adb install -r "$TEST_APK"

mkdir -p emulator-screenshots
FAILED=0

echo "=== Package & Service Registration Check ==="
adb shell dumpsys package com.lvlahti.renown.debug | grep -A 6 -E "CoreService|VpnService|ProxyService" || true

echo "=== 1/4 Running CoreServiceAndConnectivityTest ==="
adb logcat -c
adb shell am instrument -w -e class io.nekohasekai.sagernet.CoreServiceAndConnectivityTest \
  com.lvlahti.renown.debug.test/androidx.test.runner.AndroidJUnitRunner > core_test.log 2>&1 || true
cat core_test.log
cp core_test.log emulator-screenshots/ || true
adb logcat -d -v time > emulator-screenshots/logcat_core.txt || true
if ! grep -q "OK (" core_test.log; then
  echo "ERROR: CoreServiceAndConnectivityTest FAILED!"
  FAILED=1
fi

echo "=== 2/4 Running VpnConsentTest ==="
adb logcat -c
adb shell am instrument -w -e class io.nekohasekai.sagernet.VpnConsentTest \
  com.lvlahti.renown.debug.test/androidx.test.runner.AndroidJUnitRunner > emulator-screenshots/vpn_test.log 2>&1 || true
cat emulator-screenshots/vpn_test.log
adb logcat -d -v time > emulator-screenshots/logcat_vpn.txt || true
if ! grep -q "OK (" emulator-screenshots/vpn_test.log; then
  echo "ERROR: VpnConsentTest FAILED!"
  FAILED=1
fi

echo "=== 3/4 Running ServerTableLayoutTest (12-profile vertical row regression test) ==="
adb logcat -c
adb shell am instrument -w -e class io.nekohasekai.sagernet.ServerTableLayoutTest \
  com.lvlahti.renown.debug.test/androidx.test.runner.AndroidJUnitRunner > table_test.log 2>&1 || true
cat table_test.log
cp table_test.log emulator-screenshots/ || true
adb logcat -d -v time > emulator-screenshots/logcat_table.txt || true
if ! grep -q "OK (" table_test.log; then
  echo "ERROR: ServerTableLayoutTest FAILED!"
  FAILED=1
fi

echo "=== 4/4 Running ThroidScreenshotTest ==="
adb logcat -c
adb shell am instrument -w -e class io.nekohasekai.sagernet.ThroidScreenshotTest \
  com.lvlahti.renown.debug.test/androidx.test.runner.AndroidJUnitRunner > ui_test.log 2>&1 || true
cat ui_test.log
cp ui_test.log emulator-screenshots/ || true
adb logcat -d -v time > emulator-screenshots/logcat_ui.txt || true
adb pull /sdcard/Android/data/com.lvlahti.renown.debug/files/screenshots/. emulator-screenshots/ || true
ls -la emulator-screenshots/
if ! grep -q "OK (" ui_test.log; then
  echo "ERROR: ThroidScreenshotTest FAILED!"
  FAILED=1
fi

if [ "$(ls -1 emulator-screenshots/*.png 2>/dev/null | wc -l)" -lt 8 ]; then
  echo "ERROR: Expected at least 8 captured PNG screenshots!"
  FAILED=1
fi

exit "$FAILED"
