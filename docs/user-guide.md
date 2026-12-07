# User guide

The current interface uses Russian labels. This guide gives their English
meaning and includes exact labels where useful.

## Account and app settings

Select the intended HTTPS server, then sign in with email/password or Google.
Registration creates an account before signing in. The profile menu supports
password changes and logout. Expired or revoked sessions require another login.

Open the hamburger menu and choose `Настройки приложения` for the map provider,
app server, fingerprint lock and map information. These settings belong to the
phone. Tracker connectivity settings belong to the selected board.

`Вход по отпечатку` is off by default. Enabling or disabling it requires system
authentication. Enabling also requires enrolled biometrics. After the app goes
into the background, reopening requires a fingerprint, another supported
biometric or the phone's screen-lock credential. This does not extend an expired
server session. See [security](security.md) for its scope.

## Map, history and devices

Map shows the latest coordinate reported by the selected tracker. The compact
top-left panel contains the app menu, tracker selector, power/charge, known
movement mode and relative coordinate age. Tap the tracker name to expand its
actions below the panel. Unknown movement has no icon; unknown charge is a dash.

The dashboard refreshes every 30 seconds while visible. This refresh reads the
backend; it does not request a new fix every 30 seconds. The coordinate age and
telemetry receipt age describe different events. Neither proves continuous
connectivity. On this board, USB power can make battery charge unavailable.

History has Today, Yesterday and custom periods. Its point slider sits in the
top panel. Ranges are limited to 31 days and results to 10,000 points; shorten the
range if the app reports truncation. Times are displayed for the phone's local
time zone. Gaps over 30 minutes break the route line. Lines do not follow roads
and do not reconstruct travel between missing fixes.

Devices shows compact cards with a name, coordinate age and charge. Tap a name
to open its map or use the overflow menu for actions. The add button starts
Bluetooth onboarding. Portrait uses one card column, landscape two.

## Add a tracker

The board must have compatible Spurenleser firmware and unique factory cloud
credentials before the app can attach it to an account.

1. Sign in, open Devices and tap add.
2. Grant Nearby Devices access. Android 8–11 also needs location permission for
   BLE discovery and may require the system Location switch.
3. Find the tracker, connect and accept system Bluetooth pairing.
4. For a fresh tracker, enter the owner's phone and a 6–8 digit SMS PIN. The app
   creates a separate random BLE key. Existing trackers retain their owner/PIN.
5. Confirm the SIM number if available, choose or edit the APN and roaming
   setting, then save. A SIM may not report its phone number.
6. Wait for settings readback and the server's possession-proof check.

Successful setup means settings were saved and the account attachment completed.
The tracker still needs a mobile data connection and GNSS fix to upload a point.
Automatic timing belongs to the firmware; onboarding has no interval controls.

Operator presets are editable starting values. They do not prove LTE-M/NB-IoT
coverage or a SIM tariff's support. The source URLs and verification date live
in [ProviderCatalog.java](../app/src/main/java/pl/pasha/spurenleser/ProviderCatalog.java).

## Rename a tracker

Open the tracker dropdown on Map or History, or the overflow menu in Devices,
and choose `Переименовать`. Edit the existing name and save. Names must contain
text and fit within 100 UTF-8 bytes. The server stores the name for the owning
account; the app updates the map, history and device card after confirmation.
The tracker ID, recorded route and hardware settings do not change. If saving
fails, the dialog keeps the draft so it can be corrected or retried.

This action needs an internet connection to a backend with the
`POST /v1/devices/{device}/name` endpoint. It does not wait for the physical
tracker to wake or contact the server.

## Settings and commands

Open a tracker's actions and choose settings. Authenticated Bluetooth is used
when connected to the selected board. Remote reads and writes use the backend
queue when Bluetooth is unavailable. The UI distinguishes cached values, unsaved
edits, a queued write and confirmed readback. A timeout does not prove a command
was rejected. Read back before repeating a sensitive change.

PIN and APN password fields are write-only. A blank new-secret field retains the
existing value. BLE-key rotation is local and revokes other phones sharing that
key. Changing APN, roaming, server or Bluetooth can interrupt the connection.
Keep a working SMS recovery path before disabling Bluetooth.

The offline BLE settings flow can open an SMS draft containing changed settings.
The system SMS app requires the user to send it. Creating a draft does not mark
settings confirmed. Commands must fit the firmware's single-message input limit;
the app does not split an atomic batch across SMS messages.

Backend commands run when the tracker next connects. The actions menu also
shows received SMS and diagnostics. Outgoing SMS and mobile data can incur
carrier charges. Received multipart SMS is shown as numbered parts.

## Recovery and removal

If a phone has no saved BLE key, the owner can send `GET BLEKEY` by SMS from the
owner's number and enter the returned 64-character key. A temporary SMS guest
cannot retrieve it. If Bluetooth is disabled, the owner can send `BT ON`.
A lost Android bond may need to be removed and paired again; the application BLE
key is still required.

Removing a tracker from the backend deletes its server data and revokes its
cloud credential. This is not a reversible hide action. The app asks for
confirmation. Fresh factory provisioning is required to add the device again.
