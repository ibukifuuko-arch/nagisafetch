#!/usr/bin/env bash
# Build an unsigned APK only. No release credentials or developer keystore in CI.
set -euo pipefail
cd "$(dirname "$0")/.."
case ${1:-} in
  preview|candidate) variant=$1 ;;
  *) echo 'Usage: bash .ci/android.sh preview|candidate' >&2; exit 2 ;;
esac
[[ $(uname -m) == x86_64 ]] || { echo 'Android SDK Build Tools require an amd64 runner' >&2; exit 1; }
export GRADLE_USER_HOME=/home/gradle/.gradle
mkdir -p "$GRADLE_USER_HOME"
java -version
gradle --version | grep -Fx 'Gradle 8.10.2'
javac -version | grep -E '^javac 17([.]|$)'
work=$(mktemp -d); trap 'rm -rf -- "$work"' EXIT
export ANDROID_HOME="$work/sdk" ANDROID_SDK_ROOT="$work/sdk"
# Google repository2-3.xml, API 35 revision 2 and Build Tools 35.0.0.
# Pinned SHA-256 digests of the archives verified against Google's metadata.
get_sdk() {
  local name=$1 checksum=$2 dest=$3
  mkdir -p "$work/unpack" "$(dirname "$dest")"
  curl -fsSL --proto '=https' --proto-redir '=https' --connect-timeout 15 --max-time 240 --retry 2 -o "$work/sdk.zip" "https://dl.google.com/android/repository/$name"
  printf '%s  %s\n' "$checksum" "$work/sdk.zip" | sha256sum --check -
  if command -v unzip >/dev/null; then
    unzip -q "$work/sdk.zip" -d "$work/unpack"
  else
    (cd "$work/unpack"; jar xf "$work/sdk.zip")
  fi
  local items=("$work/unpack"/*)
  [[ ${#items[@]} == 1 && -d ${items[0]} ]]
  mv -- "${items[0]}" "$dest"
}
get_sdk platform-35_r02.zip 0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0 "$ANDROID_HOME/platforms/android-35"
bt="$ANDROID_HOME/build-tools/35.0.0"
get_sdk build-tools_r35_linux.zip bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88 "$bt"
test -s "$ANDROID_HOME/platforms/android-35/android.jar"
chmod +x "$bt/aapt2" "$bt/zipalign" "$bt/aidl" "$bt/aapt"
# Only pinned tools for this project, no interactive SDK download or automatic licence acceptance.
# Release is deliberately unsigned in app/build.gradle. Previews use the same binary settings.
gradle --no-daemon --max-workers=4 --console=plain -p android -Pandroid.builder.sdkDownload=false :app:assembleRelease
apk=android/app/build/outputs/apk/release/app-release-unsigned.apk
test -s "$apk"
"$bt/zipalign" -c 4 "$apk"
"$bt/aapt2" dump badging "$apk" > "$work/meta"
grep -F "package: name='cool.ibukifuuko.nagisafetch'" "$work/meta"
if [[ "$variant" == candidate ]];then
  version=$(sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p" "$work/meta")
  [[ -n "$version" && ${CNB_BRANCH:-} == "android-v$version" ]] || { echo 'Tag and Android version do not match' >&2;exit 1; }
fi
if java -jar "$bt/lib/apksigner.jar" verify "$apk" > "$work/signing" 2>&1; then echo 'Unexpected signed APK' >&2;exit 1;fi
out=NagisaFetch-$variant-unsigned.apk
cp "$apk" "$out"
sha256sum "$out" > "$out.sha256"
cat "$out.sha256"
