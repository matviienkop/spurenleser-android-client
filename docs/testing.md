# Testing and troubleshooting

## Automated checks

Run with JDK 17 and the SDK configured as described in [building](building.md).

```sh
./gradlew checkstyleSource
./gradlew pmdSource
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Checkstyle and PMD are separate invocations. Tests cover protocol helpers, server
URL validation and app-lock state. Android lint can report localization and
older-platform warnings; inspect errors and newly introduced warnings.

The [Android workflow](../.github/workflows/android.yml) runs the same checks.
Reports are under `build/reports` and `app/build/reports`; test XML is under
`app/build/test-results/testDebugUnitTest`.

## Emulator checks

Use an emulator with Google Play services for native Google sign-in and Maps.
Test both themes, portrait and landscape, font scaling and screen-reader labels.
Do not leave rotation locked or global font/theme overrides changed after QA.

Verify the account gate, expired-session handling, all three destinations,
provider switching, empty/failed history, custom dates, route point selection
and tracker selection. Verify that an app refresh does not overwrite an unsaved
settings edit. Do not send commands that change a real tracker just to inspect
its screen.

For the fingerprint lock, test enabling, disabling, success, a rejected finger,
cancellation, PIN fallback, process restart, background/resume and rotation.
The emulator must have a screen lock and enrolled fingerprint to exercise a
successful match. Tests without enrollment only verify the unavailable case and
that locked content stays hidden.

## Physical device checks before release

- Pair, reconnect and commission with the intended board revision.
- Verify permissions on an older Android version and on API 31+.
- Read back a deliberately chosen harmless settings change over BLE and remote
  transport. Confirm pending and confirmed states remain distinct.
- Check the SMS draft recipient and content; sending is a separate user action.
- Verify Google sign-in using the actual APK signing certificate.
- Exercise fingerprint and device-code fallback on a phone.
- Check slow cellular delivery, no GNSS fix, stale power telemetry and a route
  with missing points. Do not present missing data as a zero reading.

The current redesign and lock have build/static-analysis coverage and emulator
checks. Successful fingerprint recognition still needs validation with enrolled
biometrics. A previous BLE or Google test does not certify every future APK.

## Common problems

| Symptom | Check |
| --- | --- |
| Gradle fails before compilation | JDK 17, SDK 35, accepted SDK licenses and the wrapper |
| APK upgrade is rejected | Package ID and signing certificate match the installed APK |
| Google map is blank | Key inclusion, package/SHA-1 restrictions, Maps SDK enablement, Play services and provider setup |
| Google sign-in fails | Backend OAuth configuration, Android OAuth certificate and device account |
| No trackers found | Nearby Devices permission, Location on older Android, BLE enabled on board, wake/configuration window |
| BLE connects but commands fail | Correct application BLE key, not only a system bond or SMS PIN |
| Added device has no coordinate | Tracker GNSS and cellular upload, not the phone's location setting |
| Command remains queued | Tracker is asleep, offline or using a different server |
| Charge is unknown on USB | This board's sensing circuit cannot measure the cell normally on external power |
| Old value appears after unplugging USB | Check the telemetry receipt age; the app only knows what the tracker last sent |

Keep raw logs private. They may contain positions, phone numbers, device IDs or
network identifiers. Report the failing step, app/firmware version and sanitized
error, not a token or access key.
