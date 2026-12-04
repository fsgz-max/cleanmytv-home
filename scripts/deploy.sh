#!/bin/bash
# Puts CleanMyTV Home on every Android TV box on the home network in one go.
#
#   scripts/deploy.sh [--list] [--build] [--no-loops] [IP ...]
#
#   --list      only show the boxes found and the version each has; change nothing
#   --build     build the release APK first (needs signing/cleanmytv.jks and signing/password, never in git)
#   --no-loops  don't copy the living-wallpaper videos
#   IP ...      only these boxes; without them the Mac's own subnet is scanned for adb on port 5555
#
# Only TV boxes are touched (see below how they are told apart), so a phone that also listens for
# adb on the network is left alone. For each box: install the APK, compile it, grant the permissions Home
# needs (seeing running apps, changing settings), make it the Home app if it isn't, and copy the video loops
# from live/ that the box doesn't have yet (same name and size are skipped).
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PKG=io.github.wingedpanther.cleanmytv.home
APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
LOOPS="$ROOT/live"
REMOTE_LOOPS="/sdcard/Android/data/$PKG/files/live"
BUILD=0; COPY_LOOPS=1; LIST=0; TARGETS=()

for a in "$@"; do
  case "$a" in
    --list) LIST=1 ;;
    --build) BUILD=1 ;;
    --no-loops) COPY_LOOPS=0 ;;
    -h|--help) sed -n '2,15p' "$0"; exit 0 ;;
    *) TARGETS+=("$a") ;;
  esac
done

if [ "$BUILD" = 1 ]; then
  [ -f "$ROOT/signing/password" ] || { echo "No signing/password file: put the keystore password in it."; exit 1; }
  PASS="$(cat "$ROOT/signing/password")"
  export JAVA_HOME="${JAVA_HOME:-/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home}"
  echo "Building..."
  (cd "$ROOT" && ./gradlew assembleRelease --console=plain -q \
    -Pandroid.injected.signing.store.file="$ROOT/signing/cleanmytv.jks" -Pandroid.injected.signing.store.password="$PASS" \
    -Pandroid.injected.signing.key.alias=cleanyourtv -Pandroid.injected.signing.key.password="$PASS") || { echo "Build failed."; exit 1; }
fi
[ -f "$APK" ] || { echo "No APK at $APK (run with --build)."; exit 1; }

# Find the boxes: the given IPs, or every address on this subnet with adb's port open.
if [ ${#TARGETS[@]} -eq 0 ]; then
  MYIP="$(ipconfig getifaddr en0 2>/dev/null || ipconfig getifaddr en1 2>/dev/null)"
  [ -n "$MYIP" ] || { echo "No network address on this Mac."; exit 1; }
  NET="${MYIP%.*}"
  echo "Looking for adb on $NET.0/24..."
  TMP="$(mktemp)"
  # Two passes: a device whose Wi-Fi dozes (a phone, a box just waking) can miss the first knock.
  for pass in 1 2; do
    for i in $(seq 1 254); do
      ( nc -z -G 2 "$NET.$i" 5555 >/dev/null 2>&1 && echo "$NET.$i" >> "$TMP" ) &
    done
    wait
  done
  while read -r ip; do TARGETS+=("$ip"); done < <(sort -u "$TMP" | sort -t. -k4 -n)
  rm -f "$TMP"
fi
[ ${#TARGETS[@]} -gt 0 ] || { echo "No device with adb found."; exit 1; }

VERSION="$("$(ls -d /opt/homebrew/share/android-commandlinetools/build-tools/* 2>/dev/null | sort -V | tail -1)/aapt2" dump badging "$APK" 2>/dev/null | sed -n "s/.*versionName='\([^']*\)'.*/\1/p")"
echo "APK: ${VERSION:-unknown version}"

for ip in "${TARGETS[@]}"; do
  D="$ip"; case "$D" in *:*) ;; *) D="$D:5555" ;; esac
  adb connect "$D" >/dev/null 2>&1
  if ! adb -s "$D" shell true >/dev/null 2>&1; then
    adb disconnect "$D" >/dev/null 2>&1; adb connect "$D" >/dev/null 2>&1
  fi
  MODEL="$(adb -s "$D" shell getprop ro.product.model 2>/dev/null | tr -d '\r')"
  if [ -z "$MODEL" ]; then echo "[$D] not reachable, skipped"; continue; fi
  # A TV box says so one way or another: the leanback or television feature (the A95X has only the latter),
  # or "tv" in its build characteristics. A phone says none of these.
  TV="$(adb -s "$D" shell 'pm list features; getprop ro.build.characteristics' 2>/dev/null | grep -cE 'android\.software\.leanback|android\.hardware\.television|(^|,)tv(,|$)')"
  if [ "${TV:-0}" -eq 0 ]; then
    echo "[$D] $MODEL is not an Android TV device, skipped"; continue
  fi
  OLD="$(adb -s "$D" shell dumpsys package $PKG 2>/dev/null | sed -n 's/.*versionName=//p' | head -1 | tr -d '\r')"
  if [ "$LIST" = 1 ]; then echo "[$D] $MODEL: ${OLD:-not installed} (APK here: $VERSION)"; continue; fi
  echo "[$D] $MODEL: ${OLD:-not installed} -> $VERSION"

  adb -s "$D" push "$APK" /data/local/tmp/cmtv-home.apk >/dev/null || { echo "  push failed"; continue; }
  RES="$(adb -s "$D" shell "pm install -r -d /data/local/tmp/cmtv-home.apk; rm /data/local/tmp/cmtv-home.apk" | tr -d '\r' | tail -1)"
  echo "  install: $RES"
  [ "$RES" = "Success" ] || continue
  adb -s "$D" shell "cmd package compile -m speed -f $PKG >/dev/null 2>&1;
    pm grant $PKG android.permission.DUMP 2>/dev/null;
    pm grant $PKG android.permission.WRITE_SECURE_SETTINGS 2>/dev/null;
    appops set $PKG WRITE_SETTINGS allow 2>/dev/null"
  HOME_NOW="$(adb -s "$D" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME 2>/dev/null | tr -d '\r' | tail -1)"
  case "$HOME_NOW" in
    $PKG/*) ;;
    *) adb -s "$D" shell cmd package set-home-activity --user 0 $PKG/.MainActivity >/dev/null 2>&1 && echo "  made it the Home app" ;;
  esac
  # The system starts Home again right after the install, before the compile above is done, and that process
  # runs without the compiled code until it ends (on the A95X its slides and scrolls stuttered). Restart it;
  # if Home is on screen it comes straight back.
  if adb -s "$D" shell dumpsys window 2>/dev/null | grep mCurrentFocus | grep -q "$PKG"; then
    adb -s "$D" shell "am force-stop $PKG; input keyevent 3"
  else
    adb -s "$D" shell "am force-stop $PKG"
  fi

  if [ "$COPY_LOOPS" = 1 ] && [ -d "$LOOPS" ]; then
    adb -s "$D" shell mkdir -p "$REMOTE_LOOPS" >/dev/null 2>&1
    for f in "$LOOPS"/*.mp4; do
      [ -f "$f" ] || continue
      name="$(basename "$f")"
      have="$(adb -s "$D" shell stat -c %s "$REMOTE_LOOPS/$name" 2>/dev/null | tr -d '\r')"
      want="$(stat -f %z "$f")"
      if [ "$have" = "$want" ]; then continue; fi
      adb -s "$D" push "$f" "$REMOTE_LOOPS/$name" >/dev/null && echo "  loop copied: $name ($((want / 1048576)) MB)"
    done
  fi
  echo "  done"
done
