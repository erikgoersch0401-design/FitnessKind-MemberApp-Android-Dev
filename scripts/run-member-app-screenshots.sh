#!/usr/bin/env bash
# Wiederholbarer 1-Befehl-Durchlauf fuer alle Screenshots der Member App (Android)
# Nutzung (bei laufendem Emulator oder verbundenem Test-Geraet):
#   bash scripts/run-member-app-screenshots.sh [OUT_DIR] [BUILD_LABEL]
set -euo pipefail

OUT_DIR="${1:-build/member-app-screenshots}"
BUILD_LABEL="${2:-Build-$(git rev-list --count HEAD 2>/dev/null || echo dev)}"
GIT_COMMIT="$(git rev-parse --short HEAD 2>/dev/null || echo local)"
PKG="com.example.fitnesskindv6"
TEST_PKG="com.example.fitnesskindv6.test"
RUNNER="androidx.test.runner.AndroidJUnitRunner"
TEST_CLASS="com.example.fitnesskindv6.MemberAppWalkthroughTest#runCompleteMemberAppWalkthrough"

echo "=== 1/4 Baue Member App (Android) Debug APK & UI-Test APK ==="
bash ./gradlew :app:assembleDirectDebug :app:assembleDirectDebugAndroidTest --no-daemon

APK_PATH=$(find app/build/outputs/apk/direct/debug -name "*.apk" | head -n 1)
TEST_APK_PATH=$(find app/build/outputs/apk/androidTest/direct/debug -name "*.apk" | head -n 1)
echo "Installiere App: $APK_PATH"
echo "Installiere Test: $TEST_APK_PATH"
adb install -r -g "$APK_PATH"
adb install -r "$TEST_APK_PATH"

# Laufzeitberechtigungen vorab gewaehren, damit keine System-Dialoge blockieren
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb shell pm grant "$PKG" android.permission.ACCESS_FINE_LOCATION 2>/dev/null || true
adb shell pm grant "$PKG" android.permission.ACCESS_COARSE_LOCATION 2>/dev/null || true
adb shell pm grant "$PKG" android.permission.CAMERA 2>/dev/null || true

run_pass() {
  local TAG="$1"
  local MODE="$2"
  local NAV_LABEL="$3"
  local FONT_SCALE="$4"
  echo "=== Starte Durchlauf: $TAG (mode=$MODE, nav=$NAV_LABEL, font=$FONT_SCALE) ==="
  adb shell settings put system font_scale "$FONT_SCALE" || true
  adb shell am instrument -w \
    -e class "$TEST_CLASS" \
    -e profileTag "$TAG" \
    -e mode "$MODE" \
    -e buildLabel "$BUILD_LABEL" \
    -e gitCommit "$GIT_COMMIT" \
    -e navMode "$NAV_LABEL" \
    -e fontScale "${FONT_SCALE}x" \
    "$TEST_PKG/$RUNNER" || true
}

echo "=== 2/4 Pass 1: Schmaler Bildschirm, Gestensteuerung, normale Schrift (Voll-Durchlauf) ==="
adb shell wm size reset || true
adb shell wm density reset || true
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural 2>/dev/null || true
sleep 2
run_pass "narrow_gesture_font10" "full" "Gestensteuerung" "1.0"

echo "=== 3/4 Pass 2: Schmaler Bildschirm, 3-Knopf-Navigation, grosse Schrift 1.3x ==="
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton 2>/dev/null || true
sleep 2
run_pass "narrow_3btn_font13" "matrix" "3-Knopf-Navigation" "1.3"

echo "=== 4/4 Pass 3: Breiter Bildschirm (Tablet/Breit 720dp), Gestensteuerung, normale Schrift ==="
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural 2>/dev/null || true
adb shell wm size 1440x2560 || true
adb shell wm density 320 || true
sleep 2
run_pass "wide_gesture_font10" "matrix" "Gestensteuerung" "1.0"

# Anzeige zuruecksetzen
adb shell wm size reset || true
adb shell wm density reset || true
adb shell settings put system font_scale 1.0 || true

# Screenshots & JSONL-Logs vom Geraet holen
rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"
adb pull "/sdcard/Android/data/$PKG/files/walkthrough_screenshots/." "$OUT_DIR/" || true
echo "=== FERTIG: Screenshots gespeichert unter $OUT_DIR ==="
find "$OUT_DIR" -name "*.png" | wc -l | xargs echo "Anzahl PNG-Screenshots:"
