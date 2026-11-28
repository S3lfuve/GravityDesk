#!/data/data/com.termux/files/usr/bin/sh
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
src=app/src/main/java/local/gravitydesk
javac -d "$tmp" "$src/PhysicsWorld.java" "$src/TiltInput.java" "$src/ShakeDetector.java" "$src/DesktopTouch.java" tests/CoreChecks.java
java -cp "$tmp" local.gravitydesk.CoreChecks
