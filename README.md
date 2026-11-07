# Water Reminder

Offline-first Android reminder app. The app stores its schedule, quiet hours, voice and recipient settings, and reminder history in Room on the device.

## Install and first setup

Install the debug APK from `app/build/outputs/apk/debug/app-debug.apk` using Android Studio or `adb install`. On first launch:

1. Set the recipient number and review the saved reminder window, interval and weekdays.
2. Grant Phone and (if post-call SMS is enabled) SMS runtime permissions.
3. Allow exact alarms in Android's **Alarms & reminders** settings. Without it the app cannot promise an exact reminder time.
4. Grant notification permission on Android 13 and later if reminder notifications are wanted.
5. Check Permissions and Diagnostics for current system readiness. Battery optimization exemption is optional and OEM policy can still affect delivery.

The call uses the cellular SIM through Android's `ACTION_CALL`. The app records initiation and observed telephony state separately; an off-hook state does not establish that the recipient answered. SMS is claimed atomically and attempted only after an observed call termination. SMS submission and carrier delivery are separate statuses. Android restrictions, carrier behavior, permissions, SIM/network availability and process termination can prevent a call, call observation or SMS.

TTS preview uses the device's local audio output. Android does not provide an ordinary app with a supported way to inject generated speech into a cellular call uplink; local playback must not be understood as remote speech.

## Background limits

The app schedules one exact RTC alarm at a time and recalculates it after settings changes, boot, app replacement, system time changes and timezone changes. The alarm receiver runs briefly, persists a unique claim for that scheduled slot, and starts the existing call lifecycle service only when the reminder is eligible. No always-running service is used. Android force-stop suppresses normal alarms and boot delivery until the user launches the app again. Some manufacturers may impose additional battery and background restrictions; Diagnostics explains these limitations.

## Data preservation

Room migrations are additive through schema version 9. Existing settings, recipient, schedule and history are not reset. The added weekday mask defaults to all seven days for existing installs; other new options use safe feature defaults. Do not clear app storage if you need to retain local history and settings.

## Manual device verification checklist

Use a test recipient and obtain user approval before making a real call or sending a real SMS. Automated tests do neither.

- Confirm the existing recipient, schedule, DND, voice mode and history survived installation over the existing app.
- Grant/deny each permission and check that the readiness screens reflect the actual OS state.
- Set a near-future reminder and verify one cellular call; observe that history does not claim the recipient answered solely from off-hook.
- If the call terminates and SMS is enabled, verify one SMS attempt and compare submitted versus delivered status.
- Test denied call/SMS permission, no SIM/network, and an interrupted call lifecycle; check that no false success or duplicate SMS appears.
- Verify weekly day selection, overnight window and DND boundaries; lock the screen and swipe the app from Recents.
- Reboot and change timezone/time, then verify the next eligible alarm in Diagnostics.
- Force-stop behavior is an Android platform restriction; launch the app again to restore alarms.
