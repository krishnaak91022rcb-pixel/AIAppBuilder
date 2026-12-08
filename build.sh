#!/usr/bin/env bash
# मेरा हिसाब - Debug APK बिल्ड स्क्रिप्ट (Termux और Linux)
# उपयोग:  bash build.sh
# नतीजा:  ./MeraHisab.apk
set -euo pipefail
cd "$(dirname "$0")"

GRADLE_VERSION="8.7"
DIST_DIR="$HOME/.mera-gradle"
say() { printf '\n==> %s\n' "$*"; }
die() { printf '\nगलती: %s\n' "$*" >&2; exit 1; }

# ---------- 1) Java (17 या ऊपर) ----------
command -v java >/dev/null 2>&1 || die "Java नहीं मिला। Termux में चलाएँ:  pkg install openjdk-17"
JV=$(java -version 2>&1 | head -n1 | sed -E 's/.*version "([0-9]+)(\.([0-9]+))?.*/\1/')
[ "${JV:-0}" -ge 17 ] || die "Java 17+ चाहिए, मिला: $JV । Termux में:  pkg install openjdk-17"
say "Java $JV ठीक है"

# ---------- 2) Android SDK ----------
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
[ -d "$SDK/platforms/android-34" ] || die "Android SDK (platform android-34) $SDK में नहीं मिला।
ANDROID_HOME सेट करें, और SDK में platforms;android-34 व build-tools;34.0.0 इंस्टॉल करें।"
[ -d "$SDK/build-tools" ] || die "$SDK/build-tools नहीं मिला। build-tools;34.0.0 इंस्टॉल करें।"
export ANDROID_HOME="$SDK"
printf 'sdk.dir=%s\n' "$SDK" > local.properties
say "Android SDK: $SDK"

# ---------- 3) Termux/ARM पर aapt2 (Maven वाला aapt2 x86 है, फोन पर नहीं चलता) ----------
EXTRA=()
case "$(uname -m)" in
  aarch64|arm*|armv*)
    if command -v aapt2 >/dev/null 2>&1; then
      EXTRA+=("-Pandroid.aapt2FromMavenOverride=$(command -v aapt2)")
      say "ARM डिवाइस: सिस्टम aapt2 इस्तेमाल होगा"
    else
      die "ARM डिवाइस पर aapt2 चाहिए। Termux में:  pkg install aapt2"
    fi ;;
esac

# ---------- 4) Gradle ----------
GR=""
if [ -x ./gradlew ] && [ -f gradle/wrapper/gradle-wrapper.jar ]; then
  GR="./gradlew"
elif command -v gradle >/dev/null 2>&1 && gradle --version 2>/dev/null | grep -qE '^Gradle (8\.([7-9]|1[0-9])|9\.)'; then
  GR="gradle"
else
  GDIR="$DIST_DIR/gradle-$GRADLE_VERSION"
  if [ ! -x "$GDIR/bin/gradle" ]; then
    say "Gradle $GRADLE_VERSION डाउनलोड हो रहा है..."
    command -v curl >/dev/null 2>&1 || command -v wget >/dev/null 2>&1 || die "curl या wget चाहिए (pkg install curl)"
    command -v unzip >/dev/null 2>&1 || die "unzip चाहिए (pkg install unzip)"
    mkdir -p "$DIST_DIR"
    URL="https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
    if command -v curl >/dev/null 2>&1; then curl -L --fail -o "$DIST_DIR/g.zip" "$URL"; else wget -O "$DIST_DIR/g.zip" "$URL"; fi
    unzip -q -o "$DIST_DIR/g.zip" -d "$DIST_DIR" && rm -f "$DIST_DIR/g.zip"
  fi
  GR="$GDIR/bin/gradle"
fi
say "Gradle: $GR"

# ---------- 5) Debug APK बनाना ----------
say "assembleDebug शुरू (पहली बार में 5-15 मिनट लग सकते हैं)"
"$GR" assembleDebug --no-daemon --stacktrace ${EXTRA[@]+"${EXTRA[@]}"} -Dorg.gradle.jvmargs="-Xmx1536m -Dfile.encoding=UTF-8"

APK="app/build/outputs/apk/debug/app-debug.apk"
[ -f "$APK" ] || die "Build खत्म हुआ पर $APK नहीं बना। ऊपर का Error देखें।"
cp -f "$APK" MeraHisab.apk
say "सफल! APK तैयार: $(pwd)/MeraHisab.apk"
echo "फोन में इंस्टॉल: termux-open MeraHisab.apk   (या फाइल मैनेजर से खोलें)"
