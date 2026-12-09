#!/usr/bin/env bash
set -euo pipefail

APP_APK=$(ls dist-apks/*-x86_64-debug.apk | head -n 1)
TEST_APK=$(ls dist-androidtest/*.apk | head -n 1)
echo "Installing $APP_APK and $TEST_APK"
adb install -r -g "$APP_APK"
adb install -r "$TEST_APK"

mkdir -p emulator-screenshots

echo "=== Package & Service Registration Check ==="
adb shell dumpsys package com.lvlahti.renown.debug | grep -A 6 -E "CoreService|VpnService|ProxyService" || true

adb logcat -c

echo "=== 1/3 Running CoreServiceAndConnectivityTest ==="
adb shell am instrument -w -e class io.nekohasekai.sagernet.CoreServiceAndConnectivityTest \
  com.lvlahti.renown.debug.test/androidx.test.runner.AndroidJUnitRunner > core_test.log 2>&1 || true
cat core_test.log

echo "=== Dumping Relevant Logcat After CoreServiceAndConnectivityTest ==="
adb logcat -d -v time | grep -E "CoreService|SagerNet|ActivityManager|AndroidRuntime|FATAL|CoreRuntime|SagerDatabase|CoreServiceConnectivityTest|Throne|sing-box|System.err|GoLog|GoSeq|libthrone" | tail -n 200 || true

cp core_test.log emulator-screenshots/ || true
adb logcat -d -v time > emulator-screenshots/logcat_core.txt || true

if ! grep -q "OK (" core_test.log; then
  echo "ERROR: CoreServiceAndConnectivityTest FAILED!"
  exit 1
fi

echo "=== 2/3 Running ServerTableLayoutTest (12-profile vertical row regression test) ==="
adb logcat -c
adb shell am instrument -w -e class io.nekohasekai.sagernet.ServerTableLayoutTest \
  com.lvlahti.renown.debug.test/androidx.test.runner.AndroidJUnitRunner > table_test.log 2>&1 || true
cat table_test.log
cp table_test.log emulator-screenshots/ || true
adb logcat -d -v time > emulator-screenshots/logcat_table.txt || true

if ! grep -q "OK (" table_test.log; then
  echo "ERROR: ServerTableLayoutTest FAILED!"
  exit 1
fi

echo "=== 3/3 Running RenownScreenshotTest ==="
adb logcat -c
adb shell am instrument -w -e class io.nekohasekai.sagernet.RenownScreenshotTest \
  com.lvlahti.renown.debug.test/androidx.test.runner.AndroidJUnitRunner > ui_test.log 2>&1 || true
cat ui_test.log
cp ui_test.log emulator-screenshots/ || true
adb logcat -d -v time > emulator-screenshots/logcat_ui.txt || true
adb pull /sdcard/Android/data/com.lvlahti.renown.debug/files/screenshots/. emulator-screenshots/ || true
ls -la emulator-screenshots/

grep -q "OK (" ui_test.log
test "$(ls -1 emulator-screenshots/*.png | wc -l)" -ge 8
