# Spurtrak Android

[Project board](https://github.com/users/matviienkop/projects/2)

Part of [Spurtrak](https://github.com/matviienkop/spurtrak). See the project repository for architecture, hardware and links to the other components.

Native Android application 0.10.2 for the LILYGO T-SIM7000G tracker. Android 8.0/API 26 or newer. This repository contains the Android client for Spurtrak.

## Features

- Discover trackers by BLE service UUID, pair with Android, reconnect and authenticate application commands.
- Existing owner and all four trusted slots are loaded using `GET PHONES`. The owner can be edited after commissioning, with confirmation before transfer; PIN and BLE key remain unchanged. A saved PIN is shown as a state, never as a retrievable value.
- Initial owner/PIN setup on a clean tracker. The app creates an independent random 256-bit BLE key, provisions it with the owner, and encrypts the local copy using Android Keystore AES-GCM. It is not the SMS guest PIN. Backups and device transfers of secrets are excluded.
- Read/update recording and upload intervals, Bluetooth, roaming, APN credentials, backend URL, trusted numbers and SMS PIN. Read-back distinguishes saved state from edited fields. The configured backend URL is also sent to the tracker during Bluetooth onboarding.
- Poland operator presets: Virgin Mobile, Play, T-Mobile, Plus and Orange IPv4. Every entry links its source and has a verification date. Presets populate editable fields; they do not prove LTE-M/NB-IoT or roaming support for the SIM7000G. No MCC/MNC-based guessing of an MVNO.
- Standard and custom intervals. Polish nine-digit numbers are normalized to +48, while international numbers keep their supplied country code.
- GPS position from the tracker, not the phone, with fix age and UTC time. Selectable OpenStreetMap or Google Maps with provider attribution. Map display needs phone internet and sends map coordinates to the selected provider. Google Maps uses a restricted Android key loaded from private external configuration. The app does not upload the phone location or download offline tile sets.
- SMS fallback from settings Save actions when BLE is disconnected; only changed parameters enter the system SMS composer. Sending always requires the user's action; the app has no SMS read/send permission.

## Connect

Sign in first, then open the dashboard menu → Bluetooth and tracker settings.

1. Install the debug APK on a test phone. Grant Nearby Devices permissions; Android 8–11 also requires location permission and may require Location to be enabled for BLE scanning.
2. Flashing the board is a separate action. The board must be running firmware 0.4.0, not the earlier diagnostics or draft.
3. Find the tracker, connect and accept system Bluetooth pairing.
4. On a clean device, enter the owner's phone and a 6–8 digit SMS PIN, then create the owner. The application stores its separate BLE key.
5. If ownership was set over SMS or the phone was replaced, send `GET BLEKEY` **from the owner's number**, then enter the returned 64-character key in the app. Temporary SMS guests cannot retrieve it.
6. Existing phone keys reconnect automatically. The key-rotation action revokes all other phones that share the old key. Per-phone independent keys are a later extension.

Bluetooth OFF disconnects after about two seconds. Use `BT ON` by SMS from the owner to restore it. Do not disable BLE before a working SMS path is available. Forget/recreate Android pairing if link keys are lost; the separate application key is still required.

## Build

JDK 17, Android SDK platform 35 and build-tools 35.0.0, Android Gradle Plugin 8.9.2, Gradle wrapper 8.11.1. Set `sdk.dir` in an untracked `local.properties` or configure `ANDROID_HOME`.

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

No release signing key is committed. A debug APK is for testing, not store publication. This implementation uses native Java views and platform BLE APIs, with AndroidX Credential Manager, bundled Leaflet 1.9.4 and Google Maps SDK for Android 20.1.0.

## Protocol

See [BLE protocol](docs/ble-protocol.md). Commands are serialized; failed writes or timeouts are not automatically replayed. A timeout does not prove that the device failed to apply a command: read the setting back after reconnecting. Pending commands and PINs are not written to logs or preference files. Saved BLE keys are device-address-scoped.

## Verification and limits

The APK builds, protocol unit tests pass, and Android lint has no errors. Some warnings concern Russian-only text and attributes ignored on older Android versions. Firmware host tests exercise the shared protocol separately. No physical phone/BLE or SIM SMS round trip has been tested yet, and no board has been flashed for this work.

The initial BLE-only release has been extended with authenticated backend access and route history (see 0.6.0 below). CAN control, background tracking, notifications and firmware updates remain unimplemented. The map shows the last fix with age, including stale fixes. There is no fake/demo position fallback.

## Operator sources

Verified 2026-12-02. Profiles are starting values; business/private APNs and migrated SIM platforms can differ.

- [Virgin new platform](https://virginmobile.pl/pomoc-techniczna): `virgin-internet`.
- [Play](https://www.play.pl/play-expert/porady/jak-ustawic-apn-w-routerze-dla-internetu-na-karte): `internet`.
- [T-Mobile](https://www.t-mobile.pl/blog/konfiguracja-internetu-w-telefonie): `internet`, no username/password.
- [Plus modem guide, standard APN Internet](https://www.plus.pl/documents/59602/cf430c49-360f-4ae4-b64a-3901b86538a1): `internet`, no username/password.
- [Orange configuration guide](https://www.orange.pl/omnibook/konfiguracja-internetu-mms-sms-w-telefonie) and [Orange Expert IPv4 walkthrough](https://www.youtube.com/watch?v=bmGYKlZjLHs): IPv4 `internet`, username/password `internet`.
- [OpenStreetMap tile policy](https://operations.osmfoundation.org/policies/tiles/).


## Settings lifecycle (app 0.3.1)

The first configuration must be read after authorization. The last complete snapshot (without PIN, BLE key or APN password) is cached locally for offline editing, including after app restart. After disconnect, values are marked stale; saving offers a system SMS draft containing only changed parameters. The tracker SIM number is requested and remembered per BLE device. Sending and receipt of the tracker reply remain in the SMS app; composing a draft never marks settings confirmed. This settings screen chooses BLE when connected and offers SMS otherwise; the map menu provides the separate backend command queue. Connected but unauthenticated BLE does not fall back silently. Incoming multipart SMS is unsupported by the firmware, so drafts exceeding one GSM message are rejected without splitting an atomic batch. Commissioning controls are hidden for a configured device; key-entry controls are hidden after successful application authentication. Settings have three sections, each with one Save action: Access (owner, optional new PIN, trusted phones and optional key rotation), Recording and upload (intervals), and Connectivity (Bluetooth, roaming, provider/APN and backend URL). Bluetooth changes are staged until Connectivity is saved. Unchanged parameters are omitted from SET batches. A new owner that was already trusted is promoted without a duplicate slot. The previous owner loses owner privileges unless explicitly kept as a trusted contact.

Each section is saved as one atomic SET batch, then read back from the device. Other setting groups also read back after a successful save. APN password presence is shown without disclosing the password; a blank password field keeps the existing value for manual edits. Failed saves do not report success. Routine LOC/config replies no longer overwrite the UI with raw protocol text.

Validated on Android 15 emulator connected through Bumble to physical Intel AX211 and the real tracker. App upgrade preserves the encrypted BLE key. Firmware owner-transfer/rollback/role/key-preservation tests pass; the user's actual owner/PIN were not replaced during emulator validation. Build, unit tests and lint pass (existing localization/API warnings remain).

App 0.3.1 validation: assembleDebug, six protocol tests and lint passed. Emulator UI verified cached settings after restart, three section Save buttons, interval dropdowns without manual-entry controls, and the SMS fallback prompt after an offline interval edit. The prompt was cancelled; no SMS was sent and no tracker settings were changed.


## Interface (app 0.4.0)

Three fixed navigation tabs separate Map, Settings, and Connection. The top banner reports the connection state on every tab. Offline Map offers Connect; refreshing position/settings requires an authorized connection. Disconnect is only visible with an active GATT connection. Settings use three collapsed sections with one Save action per section and interval dropdowns only. Field labels remain visible after values are populated. Manual APN/server fields are hidden under additional options; the upload interval controls the current scheduled mobile exchange. Coordinates show a readable point age rather than modem UTC/protocol fields. Application-key entry is only shown on Connection when required.

### Service account (0.5.0)

In 0.5.0, the **Подключение** tab introduced Google sign-in, email/password login,
password change, and logout. Google sign-in creates an account automatically.
The API is `https://tracker.pmat.pp.ua`; backend OAuth configuration is documented
in [the backend documentation](https://github.com/matviienkop/spurtrak-backend#readme). There is no separate web frontend.

Session tokens are encrypted with an Android Keystore key separate from BLE keys,
bound to the backend origin, and expire after 24 hours. Starting with 0.6.0, Bluetooth settings are accessible only after service sign-in. Google Play services and the corresponding Android/Web OAuth
clients are required for real Google sign-in. Credentials dependencies are pinned
at 1.5.0 (compatible with compileSdk 35), Google ID at 1.1.1.


## Authenticated map interface (0.6.0)

`DashboardActivity` is the launcher. Until the encrypted session is checked with
server authorization, only login, registration and system Google sign-in are
visible. Registration creates the account and signs in; Google does not require
a separate registration. Logout and expired/revoked sessions return to login.
The internal, non-exported `MainActivity` retains BLE configuration and cached
BLE keys, accessible from the dashboard settings menu.

The map fills the available screen. Floating menu/profile icons sit above it;
route/add/refresh icons and the device card are overlaid at the bottom. Controls
have 48dp or larger targets, accessibility descriptions and long-press tooltips.
Map fitting and attribution account for the overlays. Searchable device selection
centers on the last known point; timestamps distinguish recorded positions from
live status. Refresh runs every 30 seconds while the dashboard is resumed.

Route controls select local start/end dates and times (end exclusive, maximum
31 days), default to the past 24 hours, fetch all API pages up to 10000 points,
and expose truncation explicitly. A slider inspects recorded points and their
timestamps. Clear removes the route. Lines are broken at gaps greater than
30 minutes; they connect measurements, not road-network directions. Tracker
claiming requires an administrator-provisioned ID/code, plus a user-facing name.
Missing data, missing map tiles and network errors have distinct states.

### Map providers

Settings → **Провайдер карты** selects OpenStreetMap or Google Maps. The choice is
saved on the device; switching does not clear the selected tracker or loaded
route. OSM is the default and works without a key. Leaflet JS/CSS/license are
bundled under `app/src/main/assets/map`; only visible OSM tiles load remotely,
with normal HTTP caching, attribution and an application-specific user agent.
No runtime CDN scripts, arbitrary WebView navigation or JavaScript bridge are used.

Google uses the official native SDK, with the same markers, history, timeline
inspection and camera fitting. It needs Google Play services and a configured
Android Maps API key. Store it outside all source checkouts in
`~/.config/spurtrak/secrets/android.properties` (directory mode 0700, file 0600):

```properties
GOOGLE_MAPS_API_KEY=your-restricted-android-maps-key
```

Set `SPURTRAK_ANDROID_SECRETS_FILE` to use another external file.
The `GOOGLE_MAPS_API_KEY` environment variable takes precedence. `local.properties`
is only for SDK paths; do not put keys there. Do not commit the key or build outputs. In Google Cloud project `pmat-tracker-2026`, link a billing account, enable
**Maps SDK for Android**, and restrict the key to that API and Android application
`pl.pasha.spurtrak`, with the signing certificate SHA-1. Debug SHA-1:
`03:AB:4C:53:14:FD:73:CB:16:1B:D1:A1:4E:09:E3:7A:A6:4E:F5:2E`.
Release signing requires its own restriction. OAuth client IDs for sign-in are
unrelated to this Maps API key. On 2026-12-03, billing setup was completed and a dedicated Android Maps key
was configured with these restrictions. Map tile loading was verified on the API 35
emulator via the SDK `OnMapLoadedCallback`. The manifest includes optional
`org.apache.http.legacy` for the older Google Play services renderer on this emulator;
see [Maps SDK compatibility notes](https://developers.google.com/maps/documentation/android-sdk/quick-reference). Without
a configured key, choosing Google shows an explanation and retains working OSM.
Ordinary native Maps SDK loads currently have unlimited free usage, but Google
still requires billing; additional Maps products have separate pricing.

### UX sources and prototype limits

- [Traccar reports](https://www.traccar.org/reports/): select device and period;
  use shorter ranges for large histories.
- [Wialon mobile tracks](https://help.wialon.com/en/wialon-mobile/android/user-guide/tracks):
  inspect points over time and distinguish missing measurement intervals.
- [Android accessibility](https://developer.android.com/guide/topics/ui/accessibility/apps):
  touch targets, labels and non-map alternatives via device selection.
- [OSM tile policy](https://operations.osmfoundation.org/policies/tiles/): attribution,
  identifiable requests, caching, no bulk/offline prefetch.
- [Google Maps setup](https://developers.google.com/maps/documentation/android-sdk/get-api-key)
  and [pricing](https://developers.google.com/maps/billing-and-pricing/pricing).

The backend is unchanged. Current firmware still does not upload positions over
HTTPS, so real remote positions require the uploader; BLE local position remains
available in tracker settings. No simulated positions are shipped in the app.
Device lists and histories are paginated, but current-position reads are still
per device; a batch snapshot/stream endpoint is a future fleet-scale improvement.

Validation on 2026-12-03: debug build, six protocol tests and lint passed (zero
errors, 24 warnings). Emulator checks covered auth gating, registration, claim,
two device positions, 125-point paginated history, timeline selection, provider
configuration fallback, session restore, BLE settings navigation and logout/back
navigation. Server-side session revocation was checked. All synthetic accounts,
devices and events were removed; emulator DNS overrides were restored. Google
map rendering remains blocked on Cloud billing/API-key setup, not reported as
verified. Logout removes local access immediately and revokes the specific server
token independently; a network failure reports that server revocation was not
confirmed.


## Product rename to Spurtrak (2026-12-03)

Android applicationId, namespace and Java packages are `pl.pasha.spurtrak`; the
Gradle project is `SpurtrakAndroid`. This is a separate Android installation from
`pl.pasha.tracker`, with separate app storage and Keystore aliases. The old app is
kept installed to preserve its BLE keys and session. No automatic data migration
is claimed. Google Android OAuth client `Spurtrak Android debug` is configured for
`pl.pasha.spurtrak` with the same debug SHA-1. Client ID:
`719451092951-0g4tld18ol6iohml3ffu5ab7m68qllva.apps.googleusercontent.com`. The consent-screen app name is Spurtrak. Server URL and persistent storage
identifiers are unchanged.

Google sign-in for `pl.pasha.spurtrak` was verified on emulator5580 on 2026-12-03:
the native chooser used the existing Android account and the app opened its
authenticated dashboard. Emulator Private DNS is intentionally configured as
`hostname` / `dns.google` because its original resolver still fails to resolve
the backend hostname. No router or backend DNS configuration was changed.


### Bluetooth device addition (0.7.0)

The map's Add tracker button opens a dedicated Bluetooth onboarding screen.
Discovery reads the actual firmware ID and current configuration. For a fresh
tracker the user supplies owner SMS phone/PIN, operator/APN, optional SIM phone,
roaming and recording/upload intervals. Existing owner/PIN are retained.
The backend URL is automatic; no account or Google token is sent to the tracker.
The BLE key is stored in Android Keystore before first ownership is written.
After config readback, the app requests a server challenge and relays the device
proof to bind it to the signed-in account. Duplicate retries are recoverable.
The SIM phone is saved in backend device metadata and the local SMS recipient
cache; it is displayed with the tracker on the map. Missing AT+CNUM data is normal.

Firmware 0.3.0 still has no cellular HTTPS uploader. The success screen explicitly
separates saved settings/account attachment from online telemetry availability.
Fresh hardware must first be provisioned with unique external factory credentials.
No QR code or manual device-ID entry is required. After a hardware flash erase,
remove the stale Android Bluetooth bond and pair again if Android cannot connect.

## Server and device management in 0.8.0

An unset server opens an HTTPS address form before login. The login page and map menu both allow changing it; credentials/sessions and onboarding drafts are scoped to that server. The bundled default is `https://tracker.pmat.pp.ua`; changing the phone URL does not silently redirect an already commissioned tracker. Change its SERVER setting over authenticated Bluetooth.

The map menu offers backend commands with queued/completed/failed status, received SMS with pagination and explicit tracker deletion confirmation. Commands are delivered when the board next connects; the first set covers status, location, config/network reads and recording/sending intervals. SMS multipart radio segments are shown individually with part numbers. Deletion permanently removes server-side device history and revokes its key; factory reprovisioning is required to add it again.

Map providers are OpenStreetMap and Google Maps. Maps/OAuth configuration is read from private files outside the checkout; never commit credentials or NVS images.

## Remote settings in 0.9.0

Open the map menu → Settings for the selected tracker. With no Bluetooth connection, the settings screen uses the logged-in backend session to request `GET SETTINGS`, polls results every five seconds while visible, and shows the device confirmation time. Cached snapshots are separated by server, account and device. An open request is marked waiting and does not imply the tracker saved anything.

Access, recording and connectivity settings use the command queue when Bluetooth is unavailable. The board returns a complete confirmed snapshot after a successful SET. PIN and APN password are write-only; blank fields preserve existing values. BLE key rotation remains a local authenticated Bluetooth operation. A pending read does not disable already populated fields, and incoming snapshots preserve unsaved edits. Fields are disabled only before the first snapshot or while a write awaits acknowledgement. Other sections' drafts are preserved during a save. Bluetooth remains available; its authenticated IDENTIFY must match the selected device before settings are read.

Changing APN, roaming or server may interrupt connectivity if the new configuration is wrong. The board attempts to acknowledge a server change to the original server and keeps an unacknowledged result across reboot. Remote reads and writes follow the configured connection interval and are not instantaneous.

## Separate application and tracker settings in 0.9.1

The map menu has two explicit entries. Application settings contain the map provider, application backend address and map information. Tracker settings open the selected device's configuration, including its own server address. The two addresses are labeled separately; changing either does not silently change the other.

## Automatic battery policy (0.10.1)

Manual recording/upload interval controls have been removed from tracker settings,
onboarding, saved drafts and the command picker. Firmware 0.5.0 owns the fixed
5-minute stationary cycle at 50–100%, 30-second moving samples with 2-minute uploads, and a 15-minute energy-saving cycle below 50% or with unknown voltage.
The separate power-mode settings section is removed. The map shows
approximate battery percentage, voltage, cycle and measurement time from the
owner-only battery endpoint, independently of the most recent GPS fix. Missing
battery telemetry is not displayed as 0%. The policy is implemented by firmware 0.5.0. Google account and BLE credentials survive APK upgrades.

Version 0.10.2 updates onboarding text for the firmware 0.8.0 adaptive policy.
