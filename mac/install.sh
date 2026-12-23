#!/bin/bash
# Builds the beacon, installs it in ~/Applications and starts it at login.
set -euo pipefail
cd "$(dirname "$0")"
# Optional, git-ignored: SIGN_IDENTITY=<hash from: security find-identity -v -p codesigning>
if [ -z "${SIGN_IDENTITY:-}" ] && [ -f signing.local ]; then . ./signing.local; fi
label=com.kalenwallin.nearby-beacon
app="$HOME/Applications/Nearby Beacon.app"
plist="$HOME/Library/LaunchAgents/$label.plist"
log="$HOME/Library/Logs/nearby-beacon.log"
launchctl bootout "gui/$UID/$label" 2>/dev/null || true
mkdir -p "$app/Contents/MacOS" "$HOME/Library/LaunchAgents"
cp Info.plist "$app/Contents/Info.plist"
swiftc -O main.swift -o "$app/Contents/MacOS/nearby-beacon"
# A stable signature keeps the Bluetooth permission across rebuilds.
codesign --force --sign "${SIGN_IDENTITY:-Apple Development}" "$app"
cat > "$plist" <<P
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>Label</key><string>$label</string>
<key>ProgramArguments</key><array><string>$app/Contents/MacOS/nearby-beacon</string></array>
<key>RunAtLoad</key><true/>
<key>KeepAlive</key><dict><key>SuccessfulExit</key><false/></dict>
<key>StandardOutPath</key><string>$log</string>
<key>StandardErrorPath</key><string>$log</string>
</dict></plist>
P
for _ in 1 2 3 4 5; do launchctl bootstrap "gui/$UID" "$plist" && break; sleep 1; done
launchctl print "gui/$UID/$label" >/dev/null
echo "Installed. Log: $log"
