# Screenshot gallery

These PNGs capture the native Android app running in an API 35 emulator at
1080 × 2400 pixels, with a 2400 × 1080 landscape view. The interface uses the
light theme and Russian labels. Google Maps attribution is included.

The tracker name, battery state and 25-point route are illustrative data. The
route is around Łazienki Park in Warsaw. It is not a recorded user journey. The
captures were made with an isolated local API fixture build; no demo backend,
account or fixture mode is included in the shipped app.

## Main screens

| Map | History | Devices |
| --- | --- | --- |
| <img src="images/map-portrait.png" width="240" alt="Map and tracker status"> | <img src="images/history-portrait.png" width="240" alt="Route history with time slider"> | <img src="images/devices-portrait.png" width="240" alt="Compact device card"> |

## Landscape history

<img src="images/history-landscape.png" width="760" alt="Landscape history with top panel and right navigation">

## Tracker actions and renaming

| Actions | Rename |
| --- | --- |
| <img src="images/tracker-actions.png" width="280" alt="Expanded tracker actions below the map panel"> | <img src="images/rename-tracker.png" width="280" alt="Rename tracker dialog"> |

## Updating the images

Capture the current interface with a test account or isolated fixture data.
Wait for map tiles and animations to settle. Include the provider attribution
and inspect each image for names, coordinates, phone numbers, notifications and
credentials that should not be published. Never disable screenshot protection
in a release build just to make documentation images.

Restore the normal APK and the emulator's orientation after a fixture session.
Use [the testing guide](testing.md) for behavior checks; a screenshot only shows
one visible state.
