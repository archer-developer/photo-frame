#!/bin/zsh
# Builds the signed frame APK and stages it for the NAS:
#   release/frame-<versionCode>.apk  +  release/version.json
# Then copy BOTH files into the NAS folder APP_FOLDER (default /photo-frame/_app/).
# The updater on the tablet picks it up within ~1 hour (UPDATE_MINUTES).
set -euo pipefail
cd "${0:A:h}/.."

export JAVA_HOME=${JAVA_HOME:-/Library/Java/JavaVirtualMachines/jdk-11.0.8.jdk/Contents/Home}
export ANDROID_HOME=${ANDROID_HOME:-$HOME/Library/Android/sdk}
GRADLE=${GRADLE:-/private/var/folders/0n/d1zxyg7n5g93cbnkmnf_8xc40000gn/T/opencode/tools/gradle-7.6.4/bin/gradle}
AAPT=$ANDROID_HOME/build-tools/33.0.1/aapt
APKSIGNER=$ANDROID_HOME/build-tools/33.0.1/apksigner

$GRADLE --no-daemon -q :app:assembleRelease :updater:assembleRelease

APK=app/build/outputs/apk/release/app-release.apk
VC=$($AAPT dump badging $APK | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" | head -1)
VN=$($AAPT dump badging $APK | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)
$APKSIGNER verify $APK >/dev/null

mkdir -p release
cp $APK release/frame-$VC.apk
cp updater/build/outputs/apk/release/updater-release.apk release/updater.apk
SHA=$(shasum -a 256 release/frame-$VC.apk | cut -d' ' -f1)
printf '{\n  "versionCode": %s,\n  "versionName": "%s",\n  "file": "frame-%s.apk",\n  "sha256": "%s"\n}\n' "$VC" "$VN" "$VC" "$SHA" > release/version.json

echo "Frame $VN (versionCode $VC) staged in $(pwd)/release:"
ls -la release
cat release/version.json
echo "Upload frame-$VC.apk and version.json to the NAS (upload the APK first, version.json last)."
