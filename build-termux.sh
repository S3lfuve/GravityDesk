#!/data/data/com.termux/files/usr/bin/sh
set -eu
umask 077
cd "$(dirname "$0")"

platform=${ANDROID_JAR:-${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}/platforms/android-35/android.jar}
if [ ! -r "$platform" ] && [ -z "${ANDROID_JAR:-}" ]; then
    platform=../taskscope/.build/android.jar
fi
if [ ! -r "$platform" ]; then
    printf '%s\n' 'Укажите путь к существующему Android SDK android.jar через ANDROID_JAR.' >&2
    exit 1
fi

build=$(mktemp -d "${TMPDIR:-/data/data/com.termux/files/usr/tmp}/gravity-desk.XXXXXXXX")
trap 'rm -rf "$build"' EXIT
trap 'exit 1' HUP INT TERM
mkdir -p .build "$build/stubs" "$build/classes" "$build/dex"
main=app/src/main
find tools/xposed-api -name '*.java' > "$build/stub-sources"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$platform" -d "$build/stubs" @"$build/stub-sources"
find "$main/java" -name '*.java' > "$build/app-sources"
javac --release 8 -Xlint:-options -encoding UTF-8 -Xlint:all,-options -cp "$platform:$build/stubs" \
    -d "$build/classes" @"$build/app-sources"
jar cf "$build/classes.jar" -C "$build/classes" .
jar cf "$build/stubs.jar" -C "$build/stubs" .
d8 --min-api 29 --lib "$platform" --classpath "$build/stubs.jar" \
    --output "$build/dex" "$build/classes.jar"
sed 's@<manifest @<manifest package="local.gravitydesk" @' "$main/AndroidManifest.xml" > "$build/AndroidManifest.xml"
aapt package -f -M "$build/AndroidManifest.xml" --min-sdk-version 29 --target-sdk-version 34 \
    --version-code 9 --version-name 1.0.0 -S "$main/res" -A "$main/assets" \
    -I "$platform" -F "$build/unsigned.apk"
jar uf "$build/unsigned.apk" -C "$build/dex" classes.dex
zipalign -f 4 "$build/unsigned.apk" "$build/aligned.apk"

keystore=${GRAVITY_KEYSTORE:-.build/signing.p12}
alias=${GRAVITY_KEY_ALIAS:-gravitydesk}
if [ -z "${GRAVITY_KEYSTORE:-}" ]; then
    if [ ! -f "$keystore" ]; then
        od -An -N24 -tx1 /dev/urandom | tr -d ' \n' > .build/signing-password
        keytool -genkeypair -keystore "$keystore" -alias "$alias" \
            -storepass:file .build/signing-password -keyalg RSA -keysize 3072 \
            -validity 10000 -dname 'CN=Gravity Desk Local'
    fi
    GRAVITY_KEYSTORE_PASSWORD=$(cat .build/signing-password)
fi
: "${GRAVITY_KEYSTORE_PASSWORD:?Укажите пароль ключа сборки}"
export GRAVITY_KEYSTORE_PASSWORD
apksigner sign --ks "$keystore" --ks-key-alias "$alias" \
    --ks-pass env:GRAVITY_KEYSTORE_PASSWORD --v4-signing-enabled false \
    --out "$build/GravityDesk.apk" "$build/aligned.apk"
apksigner verify --verbose "$build/GravityDesk.apk"
zipalign -c 4 "$build/GravityDesk.apk"
mv "$build/GravityDesk.apk" GravityDesk.apk
