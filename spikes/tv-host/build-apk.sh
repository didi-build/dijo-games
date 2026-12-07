#!/usr/bin/env bash
# Build the debug APK and check it. Needs an Android SDK (ANDROID_HOME) with
# platforms;android-35 and build-tools;35.0.0, i.e. a machine that can reach dl.google.com
# (Android Studio's SDK on a laptop, GitHub Actions' ubuntu runners, or the dijo-tv cloud env).
#
#   spikes/tv-host/build-apk.sh                     # stand-in test site
#   SITE=/path/to/doot/site spikes/tv-host/build-apk.sh
#   VERSION_CODE=2 spikes/tv-host/build-apk.sh      # an "update" build to test self-update
#
# Output: tvapp/app/build/outputs/apk/debug/app-debug.apk
#
# SDK setup on a fresh Linux box (accepts licenses non-interactively):
#   curl -LO https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
#   unzip commandlinetools-linux-*.zip -d $HOME/android/cmdline-tools && mv $HOME/android/cmdline-tools/cmdline-tools $HOME/android/cmdline-tools/latest
#   export ANDROID_HOME=$HOME/android
#   yes | $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses
#   $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "platforms;android-35" "build-tools;35.0.0" "platform-tools"
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${ANDROID_HOME:?set ANDROID_HOME to an Android SDK}"
JNI=tvapp/app/src/main/jniLibs
[ -f "$JNI/arm64-v8a/libclasprelay.so" ] && [ -f "$JNI/armeabi-v7a/libclasprelay.so" ] || spikes/tv-host/build-relay-android.sh
(cd tvapp && ./gradlew :core:test :app:assembleDebug -PversionCode="${VERSION_CODE:-1}" ${SITE:+-PsiteDir="$SITE"})
APK=tvapp/app/build/outputs/apk/debug/app-debug.apk
AAPT2=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)aapt2
echo "== badging"; "$AAPT2" dump badging "$APK" | grep -E "^package:|leanback|native-code|sdkVersion|targetSdk|launchable|uses-feature|uses-permission"
echo "== relay binaries in the APK"; unzip -l "$APK" | grep libclasprelay
[ -n "${SITE:-}" ] && tvapp/scripts/check-apk-site.sh "$APK" "$SITE"
echo "== checks"
"$AAPT2" dump badging "$APK" | grep -q "leanback-launchable-activity" && echo "PASS leanback launcher activity"
"$AAPT2" dump badging "$APK" | grep -q "native-code: 'arm64-v8a' 'armeabi-v7a'" && echo "PASS both ABIs"
"$AAPT2" dump xmltree --file AndroidManifest.xml "$APK" | grep -q "extractNativeLibs.*=false" && { echo "FAIL extractNativeLibs=false"; exit 1; } || echo "PASS extractNativeLibs not false"
ls -l "$APK"
