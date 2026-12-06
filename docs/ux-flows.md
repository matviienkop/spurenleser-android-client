# Android UX flows

This document describes the target experience for the Android app. The current implementation is summarized at the end of each flow where it differs.

## Main navigation

Use three signed-in destinations: **Map**, **History**, and **Devices**. Keep account and app-level preferences in the app menu. Put device settings, commands, and diagnostics in that device's detail view.

A compact floating panel shows the selected tracker, power state, movement and relative coordinate age. The hamburger menu is part of this top-left panel. Tapping the tracker name expands a dropdown below it with tracker selection, settings, commands and diagnostics. Tapping outside closes it. Map and History have no bottom sheet. The history slider appears inside the top panel below the period selector after a route is loaded.

Version 0.11.0 implements Map, History and Devices in the dashboard. Device selection and custom route dates use dialogs. Tracker settings still open `MainActivity`, which retains its Map, Settings and Connection tabs. Moving these advanced flows into a unified device-detail screen remains a later pass.

## Map

Show the last position reported by the tracker. Label it with the position's recorded time. A separate last-contact time may use the backend receive time when the API provides it. Never use phone refresh time as the tracker's contact time, and do not call an old fix live.

When position is missing, keep the map empty and explain whether the tracker has never sent a fix or the request failed. Do not invent a default marker. Keep attribution visible and retain the selected device when the map provider changes.

The app refreshes backend data every 30 seconds while the dashboard is resumed. It shows coordinate age and recorded time separately from the latest position/battery telemetry receipt. The receipt label says telemetry, not online status, because the API does not provide a complete device heartbeat.

## History

History is a separate destination. Start with a clear time-range selector and a map of recorded points. Let the user move through points on a timeline and read each point's timestamp. Mark gaps instead of connecting across missing periods. Lines represent recorded GPS samples, not road directions or continuous travel.

Keep the current 31-day range limit and 10,000-point cap visible before or during a large query. Explain when the result is truncated and offer a shorter range. An empty range, a failed request, and incomplete data need different messages.

Version 0.11.0 has a separate History destination with Today, Yesterday and custom periods. The range is limited to 31 days, the slider selects a point, and gaps over 30 minutes break the route line. Results over 10,000 points are marked as truncated.

## Devices

Show a searchable list with the device name and a clear indication when no position is available. Opening a device leads to its details, settings, command history, and diagnostics. Destructive removal requires a confirmation that names the data the server will delete.

Version 0.11.0 has a compact Devices header with an add action. Cards show name, coordinate age and charge; tapping the name opens the map. The overflow menu offers map, renaming, settings, commands, SMS, diagnostics and confirmed deletion. Portrait uses one column; landscape uses two. The tracker dropdown provides searchable tracker selection, settings, SMS, commands, diagnostics and confirmed deletion. Search within the Devices destination remains future work.

## Power and freshness

Represent these states separately:

- **Battery measured:** show the reported percentage and voltage with the measurement time when available.
- **External power:** label external power. Do not infer it from a zero or missing battery reading.
- **Unknown:** say that the tracker has no battery measurement. Do not display 0%.

Use "Last position" for the fix timestamp and "Telemetry received" for the latest available telemetry receive timestamp. If one timestamp is unavailable, omit that value or mark it unknown. Do not substitute one timestamp for the other.

Version 0.11.0 shows external power from the reported source, a measured approximate charge when available, and unknown charge explicitly. The compact card does not show voltage; detailed diagnostics remain available separately.

## Onboarding

1. Sign in to the intended service account.
2. Explain Bluetooth permissions and ask for them when the user starts discovery.
3. Find a nearby tracker and show its reported identity before setup.
4. For a new tracker, collect the owner phone, SMS PIN, SIM/APN details, and roaming choice. For an already configured tracker, retain the owner and PIN.
5. Explain operator presets as editable starting values. Do not claim that a preset proves the SIM's network support.
6. Save and read back device settings. Create or verify the BLE key, then attach the tracker to the signed-in account.
7. Report settings saved, account attachment complete, and telemetry availability as separate outcomes.

Never say that the tracker is online because Bluetooth setup succeeded. Online telemetry requires the tracker to reach its configured backend. Today, `AddDeviceActivity` performs Bluetooth discovery, setup, settings readback, and account attachment in one guided activity. Its completion text already separates saved settings and account attachment from telemetry availability.

## Settings and commands

Keep the last confirmed settings visible while a new edit is pending. Mark local edits as unsaved. On save, show whether the command is queued, completed, or failed using the server's actual state. A completed command means the device returned a result. Mark a setting confirmed only after a new device snapshot or a readback matches the requested value.

If the tracker is offline, explain that the command waits for its next connection. If a timeout leaves the result unknown, preserve that uncertainty and offer a readback. Never turn a timeout into a success state. Keep PINs, BLE keys, and APN passwords out of displayed history; show only whether a secret is set.

The current app displays remote command states as queued, completed, or failed. Its settings screen keeps a cached snapshot separate from an outstanding change and updates the confirmed timestamp from the server snapshot. BLE saves use device readback. SMS fallback opens a system draft and does not claim that the tracker applied it.

## Diagnostics

Place diagnostics in device details. Use plain labels for recorded power changes, upload outcomes, modem recovery attempts, and device boot information. Preserve event timestamps and distinguish missing diagnostics from a healthy device. Diagnostics are evidence from the tracker, not a prediction that a device is currently online.

## Optional biometric app lock

Open the application menu → Application settings → Fingerprint sign-in. The row
shows whether the lock is enabled. Enabling requires enrolled system biometrics;
both enabling and disabling require successful system authentication. The default
is off. Android may offer another enrolled biometric modality or the device's
screen-lock credential as a fallback.

This protects an existing account session on this phone. It does not replace
server authentication or extend an expired session. The app never receives or
stores fingerprint data. Returning from the background and restarting the
process require authentication; navigation inside the app and rotation retain
the current unlock. Cancelling authentication leaves the app locked, with a
retry button. Back moves the locked task into the background. Protected screens
are hidden while paused and excluded from screenshots/task previews.

The implementation uses AndroidX Biometric 1.1.0, compatible with the project's
compileSdk 35, and the BIOMETRIC_WEAK | DEVICE_CREDENTIAL combination supported
on API 26–29 as well as newer Android versions. The current 1.4 line targets a
newer compile SDK; upgrading that toolchain is a separate change.
