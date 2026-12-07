# Android design system

This document defines the design system and the implemented foundation in version 0.11.0. Remaining release checks are listed below.

## Direction

Use Material 3 components and tokens in the existing native Java views. Keep the map visually quiet so tracker markers and routes stay clear. Use teal for selection and primary actions, with neutral surfaces for information panels. Avoid decorative gradients, oversized cards, and motion that competes with the map.

The target supports light and dark themes, system font scaling, screen readers, and one-handed use. App state must remain understandable without color alone.

## Color tokens

Use semantic names in code. These values define the initial palette. Text contrast checks pass 4.5:1 for onSurface/surface, onPrimary/primary, onSecondaryContainer/secondaryContainer, onSurfaceVariant/surface, and onError/error in both themes.

| Token | Light | Dark | Use |
| --- | --- | --- | --- |
| `primary` | `#176B63` | `#83D5CB` | Main actions, selected device |
| `onPrimary` | `#FFFFFF` | `#003732` | Content on primary |
| `primaryContainer` | `#A5F1E7` | `#00504A` | Selected or emphasized surfaces |
| `onPrimaryContainer` | `#00201D` | `#A5F1E7` | Content in primary containers |
| `secondary` | `#526461` | `#B9CCC8` | Secondary controls |
| `surface` | `#F7FAF9` | `#101615` | Screen background |
| `onSurface` | `#181D1C` | `#E0E4E2` | Main text and icons |
| `surfaceVariant` | `#DDE5E2` | `#404947` | Cards and grouped information |
| `onSurfaceVariant` | `#414947` | `#C0C9C6` | Supporting text |
| `outline` | `#717976` | `#89938F` | Borders and dividers |
| `error` | `#BA1A1A` | `#FFB4AB` | Errors and failed states |

Do not use teal as the only signal for a state. Pair color with a label or icon. Keep map tiles, route lines, and tracker markers distinct from app controls.

## Layout and type

Use a 4 dp base grid. The spacing tokens are 4, 8, 16, and 24 dp. Use 16 dp as the standard content inset, 24 dp between major sections, and 8 dp between a label and its value. Avoid one-off spacing values unless a platform component requires them.

Use the Material 3 type roles for screen titles, section titles, body text, labels, and supporting text. Use sentence case. Keep timestamps and numeric readings legible at the user's font scale; allow wrapping instead of clipping.

Interactive controls have a minimum 48 by 48 dp touch target. Icon buttons need a visible label or a descriptive accessibility label. Reserve 56 dp or more for bottom navigation and leave system insets clear.

Use compact corner shapes for fields and list rows, and larger rounded corners for floating panels. Elevation should separate a floating panel or map control from the map without a heavy shadow.

## Shared components

- **Device row.** Name, stable device identifier when needed, latest known state, and an action to open details.
- **Freshness label.** Shows the event type and its timestamp, such as "Last position" or "Last contact".
- **Power state.** Shows a measured battery level, external power, or unknown measurement as separate states.
- **Command state.** Shows queued, completed, or failed from the server. A setting is confirmed only after the device snapshot or readback confirms it.
- **Setting row.** Shows the last confirmed value beside any unsaved edit. Secrets show only whether a value is set.
- **History timeline.** Selects a recorded point and displays its recorded time. Gaps remain visible.
- **Map controls.** Use 48 dp targets, accessible labels, and enough map padding to keep markers visible around panels.
- **Empty and error states.** State what data is missing and offer a next action, such as refresh, connect, or sign in.

## Current implementation

Version 0.11.0 uses Material Components 1.13.0 with Java Views and AppCompat activities. The shared DayNight theme supplies semantic colors. Google Maps has light and dark map styles with POI clutter hidden; OpenStreetMap keeps its provider tile style and uses themed controls.

The dashboard has Map, History and Devices destinations. Map and History use the map as the full canvas, with one compact floating panel at the top left containing the hamburger menu and tracker summary. There is no bottom sheet or permanently expanded side panel. The summary shows the selected tracker, power/charge, movement icon and relative coordinate age. Tapping the tracker name opens a scrollable dropdown directly below the panel, with searchable tracker selection, relative data age and actions; tapping outside closes it. Actions use icons with short labels; status icons have accessible names and tooltips. Unknown charge is a dash. Battery icons indicate charge only; energy saving uses a leaf; the mode indicator is hidden until the mode is known. History substitutes a day/period menu in the summary and shows the point time and slider inside the same top panel, below the period selector, only when a route is loaded. Route times omit year and seconds. Loading, errors and route counts appear in the summary when relevant; routine tracker counts are omitted. Devices uses a compact header with menu and add controls. Cards show the tracker name, relative coordinate age and charge; tapping the name opens the map and an overflow menu provides tracker actions. The selected tracker has an accent outline. Cards use one column in portrait and two in landscape. Settings, account and onboarding use Material fields, buttons, switches and dialogs.

The map distinguishes the coordinate timestamp from the latest position/battery telemetry receipt. That receipt is not a heartbeat and does not prove the device is online. Marker color indicates selection, not connectivity. External power with an unknown charge is shown explicitly.

## Remaining release checks

Verify physical-phone Bluetooth pairing, SMS handoff and Google sign-in after the component migration. Test large font sizes and screen-reader navigation across the complete settings and onboarding flows. Some advanced actions still use dialogs; migrating them to dedicated screens is a later UX pass. No notification, live tracking or wake-on-demand capability is implied by this redesign.

## Screenshot policy

Release builds keep screenshot capture protection enabled on app screens. Debug builds allow screenshots for QA when the biometric app lock is off. Enabling the lock protects debug screens too. Test captures must not contain real account credentials, PINs, BLE keys, or APN passwords.

## Validation

The debug APK builds with JDK 17. Unit tests, Android lint, Checkstyle and PMD
pass. The emulator checks cover map rendering, history loading, custom periods,
Devices, the compact tracker dropdown, tracker settings, light/dark themes and
settings text at font scale 1.3. Background/reopen and rotation checks confirm
that locked content stays hidden.

These checks do not replace physical-device BLE/SMS testing, successful biometric
authentication or a complete accessibility audit. Use the [testing checklist](testing.md)
for release verification. Restore emulator theme, font scale and rotation settings
after QA.

## Landscape layout

In landscape, dashboard navigation moves to a right rail. The floating summary is 360 dp wide; the loaded-route slider shares the summary panel width. Neither reserves map width. Portrait uses the same controls with widths constrained by the screen. Rotation retains the selected destination, device and history period. System insets are applied by the dashboard root without duplicating them in the navigation rail.
