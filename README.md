# T3 Nearby Mute

Mutes T3 Code's Android alerts while the phone is near a Mac that is in use.

- `mac/`: a background app that broadcasts a Bluetooth LE beacon while the Mac is unlocked and has had recent keyboard or mouse input. Its menu bar icon shows the status, pauses the beacon and sets the idle limit (5 minutes by default). Quitting lasts until the next login; a crash restarts it.
- `android/`: keeps T3 Code's `agent-alerts` channel silent. Each alert triggers one scan of up to 5 seconds. Near: the alert is dismissed. Away, or if anything fails: the channel is made loud and the alert is delivered again.

## Install

    mac/install.sh                 # approve the Bluetooth prompt; without an Apple signing certificate, set SIGN_IDENTITY=-
                                   # with several, put SIGN_IDENTITY=<hash> in mac/signing.local
    cd android && ANDROID_SERIAL=<serial> ./gradlew installDebug

    P=com.kalenwallin.nearbymute
    adb shell pm grant $P android.permission.BLUETOOTH_SCAN
    adb shell pm grant $P android.permission.POST_NOTIFICATIONS
    adb shell cmd companiondevice associate 0 $P <Mac Bluetooth address>
    adb shell cmd notification allow_listener $P/$P.MuteService
    adb shell cmd deviceidle whitelist +$P

Android only lets a companion-device app change another app's channels, which is what the `associate` step is for.

## Remove

Turn the switch in the app **off first**. That restores T3 Code's channel; uninstalling while it is on leaves T3 Code silent until its channel is changed in Android settings.

    launchctl bootout gui/$UID/com.kalenwallin.nearby-beacon
    rm ~/Library/LaunchAgents/com.kalenwallin.nearby-beacon.plist
    rm -r ~/Applications/"Nearby Beacon.app"

## License

[MIT](LICENSE)
