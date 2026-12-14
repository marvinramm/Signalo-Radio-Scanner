<p align="center">
  <img src="docs/icon.png" width="128" alt="Signalo icon">
</p>

<h1 align="center">Signalo</h1>

<p align="center">
  <b>Sees every radio signal around you and helps you find where it comes from</b><br>
  Bluetooth, AirTags and other trackers, Wi-Fi, cell towers and satellites, with <b>direction finding</b> and a <b>position estimate</b>. No account, no cloud, no ads.
</p>

<p align="center">
  <a href="../../releases/latest"><b>⬇ Download the latest release</b></a>
</p>

---

## Contents

- [Screenshots](#screenshots)
- [Features](#features)
- [Installation](#installation)
- [Usage](#usage)
- [Finding a signal source](#finding-a-signal-source)
- [Settings](#settings)
- [What the data means](#what-the-data-means)
- [How it works](#how-it-works)
- [Permissions & privacy](#permissions--privacy)
- [Limitations](#limitations)
- [Why isn't it as precise as an iPhone?](#why-isnt-it-as-precise-as-an-iphone)
- [Troubleshooting](#troubleshooting)
- [Languages](#languages)
- [Development](#development)
- [License](#license)

> 🌍 The app is available in **English, German, French, Spanish, Italian and Dutch** and follows your system language. See [Languages](#languages).

## Screenshots

| Locate | Facing the source | 3D measuring |
|---|---|---|
| <img src="docs/screenshots/locate-en.png" width="250" alt="Locate: big arrow to the source and the distance"> | <img src="docs/screenshots/locate-aligned.png" width="250" alt="The card turns green while the phone points at the source"> | <img src="docs/screenshots/locate-3d.png" width="250" alt="3D sphere of measured directions with the estimated source direction and hold advice"> |

| How to turn | Bluetooth | Wi-Fi |
|---|---|---|
| <img src="docs/screenshots/locate-turning.png" width="250" alt="Illustration of how to hold the phone while turning"> | <img src="docs/screenshots/ble-en.png" width="250" alt="Bluetooth tab with an AirTag separated from its owner"> | <img src="docs/screenshots/wifi-en.png" width="250" alt="Wi-Fi tab with channel chart"> |

| Cellular | GNSS | First start |
|---|---|---|
| <img src="docs/screenshots/cell-en.png" width="250" alt="Cellular tab"> | <img src="docs/screenshots/gnss-en.png" width="250" alt="GNSS sky view"> | <img src="docs/screenshots/onboarding-en.png" width="250" alt="Introduction with permissions and tips"> |

| Settings | Dark mode | AMOLED + Ocean theme |
|---|---|---|
| <img src="docs/screenshots/settings-en.png" width="250" alt="Settings"> | <img src="docs/screenshots/locate-dark.png" width="250" alt="Locate in dark mode"> | <img src="docs/screenshots/ble-ocean-black.png" width="250" alt="Pure black with the Ocean colour theme"> |

Screenshots in the other languages are in [docs/screenshots](docs/screenshots). They are rendered from sample data by `./gradlew testDebugUnitTest -Pscreenshots`.

## Features

- 🔵 **Bluetooth LE & Classic**: every device in range, with live signal strength, distance estimate, signal history and the fully decoded advertising data (flags, services, manufacturer and service data, TX power, raw bytes).
- 🏷️ **Finds trackers**: recognises **AirTags and other Find My devices**, **Samsung SmartTag**, **Tile**, **Chipolo** and **Google Find My Device** trackers, and shows whether a tracker is **separated from its owner**, the state Apple and Google use for anti-stalking alerts. Battery level for Find My devices.
- 🔎 **Knows what it sees**: iBeacon and Eddystone beacons (UID, URL, telemetry), AirPods and Beats models, iPhones/Macs and their activity, Google Fast Pair, Microsoft Swift Pair, Corona-Warn-App signals and 40+ manufacturers.
- 📶 **Wi-Fi in depth**: SSID, BSSID, channel, band (2.4/5/6 GHz), channel width, Wi-Fi generation (4/5/6/7) and a **channel spectrum chart**.
- 🔐 **Encryption details** read straight from the beacon: WPA/WPA2/WPA3/Enterprise/OWE, ciphers, key management, protected management frames (802.11w), SAE hash-to-element, plus the **router's manufacturer, model and serial number** from WPS.
- 📊 **Access point internals**: connected clients and channel utilisation (BSS load), MIMO streams, data rates, country, DTIM, fast roaming (802.11k/v/r), Hotspot 2.0, Wi-Fi 7 multi-link, chipset vendor hints.
- 📏 **Wi-Fi RTT**: distance to access points that support 802.11mc, accurate to about 1–2 m.
- 🗼 **Cell towers**: serving and neighbour cells for 2G, 3G, 4G and 5G (also 5G NSA) with cell ID, eNodeB and sector, PCI, TAC, band and frequency, RSRP/RSRQ/SINR and the distance from the timing advance.
- 🛰️ **GNSS**: all satellites of GPS, GLONASS, Galileo, BeiDou, QZSS, SBAS and NavIC with signal strength, frequency band (L1/L5/E5…) and a sky view.
- 🧭 **Precision-style locating**: a big arrow points to the source, the distance is shown in large type, and the screen turns green when you face the source and shows *Here* when you reach it. The direction is measured continuously while you move and turn, with an illustration of how to hold the phone.
- 📳 **Haptic locating**: taps that speed up as you get closer, a firmer tap while you face the source and a rising confirmation when you arrive, so you can search without looking. Alternatively a smooth sine-wave vibration or Geiger counter pulses.
- 🌐 **3D measuring**: aim the phone up, down and around; a rotatable sphere shows the signal per direction and estimates whether the source is above or below you.
- 🤳 **Best way to hold your phone**: Signalo notices how you hold the phone (flat or upright, portrait or landscape), compares the signal in each hold and tells you, for example, *hold it flat in landscape: about 6 dB stronger*. The direction is correct in every hold.
- 🧭 **Position estimate**: walk around a distant source and Signalo estimates where the transmitter is.
- ⚡ **Faster Wi-Fi without developer options**: scans spaced evenly within Android's limit, results from other apps' scans picked up for free, the connected network measured every second and Wi-Fi RTT ranging several times per second while locating.
- 👋 **Introduction on first start**: explains each permission and what else helps (location, Bluetooth, optional Wi-Fi scan throttling).
- 🎨 **Make it yours**: six colour themes or your wallpaper colours (Material You), light/dark/system, pure black for OLED, adjustable corner rounding and text size.
- ⚙️ **Lots of settings**: scan mode, signal filters, distance model, smoothing, Geiger volume, vibration, units, start screen, CSV format and more.
- 📤 **CSV export** of Bluetooth and Wi-Fi scans, ready for Excel or LibreOffice.
- 🪶 **Lightweight**: no Google Play services, no internet permission, no trackers.

## Installation

1. Download `Signalo-x.y.z.apk` from [**Releases**](../../releases/latest) to your phone.
2. Open it and allow installing from this source when Android asks.
3. On first start, the introduction explains the permissions. Allow **Location** and **Nearby devices**: Android only hands out Bluetooth, Wi-Fi and cell data to apps with these permissions.
4. To update, install the new version over the old one.

> **Updating from 1.0.0:** from 1.1.0 on, releases are signed with a new private key. Uninstall 1.0.0 once, then install the new version. Later updates install over it as usual.

Requires **Android 8** or newer. Wi-Fi details from information elements need Android 11+, RTT needs Android 9+ and a supporting phone.

## Usage

The app has five tabs:

| Tab | Shows |
|---|---|
| **Bluetooth** | All BLE and (optionally) Classic devices, strongest first. Tap a device for every detail. *Trackers only* filters for AirTags & co. |
| **Wi-Fi** | All access points, the channel chart per band and your current connection. Tap an access point for encryption, WPS, load and roaming details. |
| **Cellular** | The cell you are registered in and the neighbour cells your modem sees. |
| **GNSS** | Your position and all satellites in view, with a sky plot. |
| **Locate** | Tracks one signal source. Start it from here or with **Locate** on any entry in the other tabs. |

Greyed-out entries haven't been heard for a while. The share button exports the current list as CSV, the ⚙️ button opens the settings.

## Finding a signal source

1. **Follow the signal.** Open the source in **Locate** and walk around. The large number is the distance (or the signal strength when no distance is known); *warmer ↑* / *colder ↓* tells you whether it is improving. Keep your eyes free with **Vibration** and/or the **Geiger sound**: the closer you get, the faster the taps.
2. **Find the direction.** Hold the phone flat in front of your chest, screen up, and turn slowly on the spot (about 20 s per turn); the screen shows an illustration of this. Your body blocks the signal from behind (5–15 dB at 2.4 GHz), so the direction with the strongest signal points to the source. The direction is measured all the time: old measurements fade out after about a minute, so the arrow follows you as you walk. When you face the source (±15°) the card turns **green** and the phone gives a **firmer tap**. **Measure again** starts a fresh turn.
3. **Go 3D and find the best hold.** Tap **Add 3D measuring** in the big card (or **Start 3D measuring** below it) and aim the leading edge of the phone like a torch: ahead, up, down and around. The sphere fills with the signal per direction (drag to rotate it) and shows the estimated direction including *above/below you*; the big arrow then uses it too, tilts with the height and shows a height scale. Try holding the phone sideways or upright too: phone antennas don't receive equally in all positions and your hand can cover them, so on many phones one hold is several dB better. Signalo compares the holds facing the same direction and tells you which one is best for your phone. It also corrects the direction finding for it, so switching holds doesn't distort the arrow.
4. **Arrive.** Right at the source the card shows **Here** and the phone confirms with a rising triple tap.
5. **Estimate the position.** For sources further away, tap **Start recording** and walk around the area (20 m or more, the more varied the better). Signalo combines your GPS positions with the signal strength, fits a radio propagation model and shows the estimated transmitter position with an uncertainty radius. **Open in maps** shows it in your maps app.

**Unknown tracker following you?** The Bluetooth tab warns when a tracker that is separated from its owner is nearby. If the same one keeps showing up wherever you go, use Locate to find it, and check bags, jackets and the car. AirTags rotate their address about once a day, so a new address can be the same tag.

## Settings

Open them with ⚙️ in the top right of any tab. Everything takes effect immediately.

| Section | Options |
|---|---|
| **Appearance** | Theme (system/light/dark), colour theme (Signalo, Ocean, Forest, Sunset, Rose, Graphite) or wallpaper colours on Android 12+, pure black (AMOLED), corner rounding, text size, navigation labels, start screen |
| **Bluetooth** | Scan mode (fast/balanced/battery saver), Bluetooth Classic on start, tracker warning, hide weak signals, remove after, distance model (signal at 1 m, path loss exponent) |
| **Wi-Fi** | Fast scan on start, hide weak signals, remove after, distance model (transmit power, path loss exponent) |
| **Cellular** | Refresh interval |
| **Locate** | Signal smoothing, Geiger volume, vibration on by default, vibration pattern (precision taps, sine wave, Geiger pulses), vibration strength, double pulse on best signal, tap when pointing at the source, keep screen on |
| **General** | Metric or imperial units, CSV separator, reset all settings, show the introduction again |

## What the data means

| Value | Meaning |
|---|---|
| **RSSI (dBm)** | Received signal strength. −30 is very strong, −90 very weak. 6 dB more is roughly half the distance. |
| **Distance** | Estimate from the signal strength using a path loss model. Walls, bodies and antennas easily change it by a factor of 2–3; use it as a trend. RTT and timing advance are much more accurate. |
| **Separated from owner** | A Find My tracker sends a long *offline finding* message when its owner's iPhone isn't nearby; Google trackers switch to *unwanted tracking* mode. |
| **PMF required** | The network protects management frames (802.11w), which prevents deauthentication attacks. Mandatory for WPA3. |
| **WPS configured / AP setup locked** | WPS is enabled on the router. *Locked* means the router blocks the WPS PIN after failed attempts. |
| **BSS load** | Number of clients and how busy the channel is, as reported by the access point. |
| **Random MAC** | The locally administered bit is set: a privacy address of a phone, or an extra virtual access point. |
| **Timing advance** | How far the phone has to send early so its signal reaches the tower in time; one LTE step ≈ 78 m. |
| **C/N0 (dB-Hz)** | Satellite signal quality. Above 30 is good, above 40 is excellent. |

## How it works

```
 Bluetooth LE / Classic ─┐
 Wi-Fi scan + IEs ───────┤                ┌─ lists, details, CSV
 Cell info ──────────────┼─ scanners ─────┤
 GNSS status ────────────┘   (samples)    └─ Locator ─┬─ Kalman filter ─ distance, trend, sound
 Rotation vector (compass) ──────────────────────────┼─ DirectionFinder (36 sectors, body shadow)
 GPS position ────────────────────────────────────────┴─ PositionEstimator (path loss fit)
```

- **Bluetooth** runs an unfiltered low-latency scan (with extended advertising on supporting phones) and restarts it every 20 minutes, because Android stops unfiltered scans after 30. Advertising data is parsed byte by byte; Apple's Continuity messages, Eddystone frames and the Find My status byte are decoded from public research ([furiousMAC/continuity](https://github.com/furiousMAC/continuity), [OpenHaystack](https://github.com/seemoo-lab/openhaystack), [AirGuard](https://github.com/seemoo-lab/AirGuard)).
- **Wi-Fi** reads the information elements of every beacon (Android 11+) and decodes RSN, WPA, WPS, BSS load, HT/VHT/HE/EHT capabilities and more. RTT uses Android's `WifiRttManager` and averages five rounds.
- **Signal smoothing:** a one-dimensional Kalman filter per source removes the typical ±5 dB jitter without lagging much behind real changes.
- **Orientation:** the facing direction is the horizontal part of (leading edge − screen normal), which stays correct whether the phone is flat, tilted or upright, in portrait or landscape (screen rotation, or gravity when the screen doesn't rotate). The classic compass azimuth breaks down when the phone is upright and is 90° off in landscape.
- **3D measuring** collects the signal in 24 × 6 direction cells (azimuth × elevation). Because gravity tells where the floor is, the elevation of a source up to 5 m away is kept between the floor and the ceiling at its estimated distance.
- **How accurate can it get?** With signal strength alone, one turn gets close to the physical limit (about 11° median error in simulation, Signalo reaches 12°). Two things help beyond that: a second turn (about 8°) and holding the phone close to your chest, so your body shadows the signal more strongly (about 6°). iPhones reach a few degrees with UWB, which measures the angle of arrival directly; Android phones can't do that for AirTags. Up/down is rougher than left/right: the body shadows only horizontally, for elevation only the phone's own antenna pattern helps.
- **Hold comparison:** signals are kept per hold and per 30° facing sector; the gain between two holds is the mean difference over the sectors where both were measured, so where you happened to face doesn't fake a difference.
- **Direction estimate:** instead of taking the strongest sectors, Signalo fits a smooth model to all measurements (a cosine around the circle, a dipole-like gradient on the sphere for 3D) with robust least squares, so single noisy packets and deep fades barely move the arrow. The same fit gives the ± uncertainty shown in the precision view. The precision view uses whichever of the 2D and 3D estimates is more certain.
- **Direction finding** collects the signal strength in 36 compass sectors while you turn. The bearing is the power-weighted circular mean of the sectors; the confidence combines the spread between the strongest and weakest direction, how much of the circle was covered and how concentrated the strong directions are. The compass refers to true north (magnetic declination is corrected once a GPS position is known).
- **Position estimate:** below 15 m of walking, it is the power-weighted centroid of your positions. Beyond that, Signalo searches a grid around your path for the point where the log-distance model `RSSI = A − 10·n·log₁₀(d)` (with a fitted `A`) matches your measurements best, and derives the uncertainty from how flat the error surface is.

## Permissions & privacy

Signalo has **no internet permission, no analytics, no ads and no accounts**. Scans stay on your phone and are only shared when you export them yourself.

| Permission | Why |
|---|---|
| Location (precise) | Android returns Bluetooth, Wi-Fi and cell scan results only with it; GPS for the position estimate and the sky view |
| Nearby devices (Bluetooth scan/connect) | Bluetooth scan and device names (Android 12+) |
| Nearby Wi-Fi devices | Wi-Fi scan and RTT (Android 13+) |
| Wi-Fi state | Start scans and read the current connection |
| Vibrate | Haptic feedback while locating |

## Limitations

- **Distances from signal strength are rough.** Use them to compare and to follow a trend, not as a measurement.
- **Direction finding** needs a compass sensor and works best outdoors or in large rooms. Reflections indoors can point to a wall or window the signal comes through.
- **Wi-Fi scans are throttled by Android** to 4 every 2 minutes for apps in the foreground. Signalo spaces them every 30 s and also uses results of scans by the system and other apps. While locating, your **connected** network is measured every second and access points with **Wi-Fi RTT** several times per second, independent of the limit. Only for live tracking of *other* access points without RTT does turning off *Developer options → Wi-Fi scan throttling* help (scans every 3 s, slightly more battery).
- **Tracker detection** relies on what the tracker broadcasts. Trackers that are near their owner, some third-party Find My accessories and trackers with modified firmware can't always be told apart from other devices.
- **Cell data** depends on what the modem reports: many phones don't report neighbour cells or 5G cells in NSA mode, and the timing advance is only known for the serving cell while connected.
- Android doesn't allow apps to sniff raw radio traffic, so hidden SSIDs, connected clients' MAC addresses or data contents are not visible.

## Why isn't it as precise as an iPhone?

Precision Finding on the iPhone doesn't use Bluetooth signal strength. It measures the **time of flight of ultra-wideband (UWB) pulses** between the iPhone's U1/U2 chip and the AirTag, and the **angle of arrival** across several antennas. That gives distance to within a few centimetres and the direction without turning around, several times per second.

Signalo can only work with what Android gives every app:

- **Bluetooth:** only the signal strength (RSSI), which fluctuates by ±5 dB through reflections and bodies. Direction therefore comes from the body-shadow method (turn once), distance is an estimate.
- **UWB on Android** exists on a few phones (e.g. Pixel Pro, Galaxy S Ultra), but it only works with UWB accessories that follow the FiRa/Android protocol. AirTags only answer UWB ranging from their owner's iPhone via Find My, so no Android app can range them with UWB.
- **Wi-Fi RTT** (802.11mc/az) is the closest thing on Android: real distance measurements to supporting access points with 1–2 m accuracy. Signalo uses it automatically when locating such an access point.

What Signalo does to come close: the same kind of large arrow, distance display and haptics as precision finding, direction measured continuously instead of one sweep, and the strongest possible filtering of the signal.

## Troubleshooting

**No devices or networks appear**
- Allow *Location* and *Nearby devices* (Settings → Apps → Signalo → Permissions) and turn on location.
- For Wi-Fi, Wi-Fi must be on, or *Wi-Fi scanning* enabled under *Location → Location services*.

**"The Bluetooth scan failed"**
Turn Bluetooth off and on again. Android blocks apps that start more than five scans in 30 seconds; wait a minute.

**Wi-Fi updates only every 30 seconds**
That's Android's scan throttling (4 scans per 2 minutes). Your connected network and RTT access points update faster while locating. For everything else, turn throttling off in the developer options and enable *Fast scan* in the Wi-Fi tab.

**The direction arrow jumps around**
Calibrate the compass (move the phone in a figure eight), keep away from metal and magnets, and turn more slowly. Repeat with *Reset* if the first turn was too fast.

**The position estimate is far off**
Walk a larger area around the suspected position, not just a straight line, and wait for a GPS accuracy below 10 m.

## Languages

| Language | |
|---|---|
| 🇬🇧 English | default (also used for all other system languages) |
| 🇩🇪 German | |
| 🇫🇷 French | |
| 🇪🇸 Spanish | |
| 🇮🇹 Italian | |
| 🇳🇱 Dutch | |

The app uses your system language automatically. On **Android 13+** you can also pick a different language just for Signalo: *Settings → Apps → Signalo → Language*.

**Adding a language:** copy `app/src/main/res/values/strings.xml` to `values-<code>/strings.xml` (e.g. `values-pt`), translate the texts (keep placeholders like `%1$s` and `%1$d`), and add the code to `localeFilters` in `app/build.gradle.kts`. Corrections to existing translations are very welcome.

## Development

```bash
./gradlew assembleDebug          # debug APK   → app/build/outputs/apk/debug/
./gradlew assembleRelease        # release APK → app/build/outputs/apk/release/
./gradlew testDebugUnitTest      # unit tests for parsers, direction finding and position estimate
./gradlew lintDebug              # Android Lint
```

Requirements: JDK 17+, Android SDK with platform 36.

| File | Purpose |
|---|---|
| `parser/BleAdvertisementParser.kt` | Splits BLE advertising data into AD structures and fields |
| `parser/AppleContinuity.kt` | Apple Continuity messages: Find My, iBeacon, Proximity Pairing, Nearby Info |
| `parser/DeviceClassifier.kt` | Recognises trackers, beacons and device types |
| `parser/WifiIeParser.kt` | 802.11 information elements: RSN, WPA, WPS, BSS load, HT/VHT/HE/EHT… |
| `parser/WifiSecurity.kt` | Security summary from Android's capabilities string |
| `scan/BleScanner.kt` | BLE scan and Bluetooth Classic discovery |
| `scan/WifiScanner.kt` | Wi-Fi scan, connection info, RTT ranging |
| `scan/CellScanner.kt` | Cell info for GSM, UMTS, LTE and NR |
| `scan/GnssScanner.kt` | Satellites and position |
| `locator/Locator.kt` | Tracks one source: filter, sound, direction, position |
| `locator/Compass.kt` | Phone orientation: facing direction for every hold, aim direction, hold detection |
| `locator/Finder3D.kt` | 3D direction finding and hold comparison |
| `ui/screens/Sphere3D.kt` | Rotatable 3D sphere view |
| `locator/DirectionFinder.kt` | Body-shadow direction finding, continuous with fading old samples |
| `ui/screens/PrecisionView.kt` | Large arrow/distance view and the holding illustration |
| `ui/screens/OnboardingScreen.kt` | Introduction on first start |
| `locator/PositionEstimator.kt` | Transmitter position from walked measurements |
| `util/CellMath.kt`, `util/RadioMath.kt` | Bands, channels, frequencies, distance models |
| `settings/Settings.kt` | All settings, stored on the device |
| `ui/` | User interface (Jetpack Compose, Material 3) |
| `ui/theme/Theme.kt` | Colour themes, AMOLED, shapes and text size |
| `res/values*/strings.xml` | UI texts per language |

GitHub Actions builds and tests every push (artifact **Signalo-debug-apk**). Releases are created by the release workflow, see [docs/RELEASE.md](docs/RELEASE.md).

**Signing:** official releases are signed with a private key that is stored only as GitHub secrets (`SIGNALO_KEYSTORE_BASE64`, `SIGNALO_KEYSTORE_PASSWORD`, `SIGNALO_KEY_ALIAS`, `SIGNALO_KEY_PASSWORD`). Your own builds use the public development key in `signing/`, so they install side by side with each other but can't replace the official app.

Changes are listed in the [CHANGELOG](CHANGELOG.md).

## License

Signalo is **source-available** under the [PolyForm Noncommercial License 1.0.0](LICENSE.md).

| | |
|---|---|
| ✅ Private use | free |
| ✅ Modifying, sharing and further developing it for noncommercial purposes | free, **with attribution**: keep the copyright notice and name *Signalo by marvinramm* with a link to this repository |
| ✅ Use by noncommercial organizations (schools, charities, public institutions) | free, with attribution |
| ❌ **Commercial use** (selling, monetizing, use in or by companies, paid services) | **not permitted**. See [COMMERCIAL.md](COMMERCIAL.md) |

Copyright © 2026 marvinramm

---

*Signalo is an independent project and is not affiliated with or endorsed by Apple, Google, Samsung, Tile or Chipolo. "AirTag", "Find My", "iBeacon", "SmartTag", "Tile", "Chipolo", "Eddystone" and "Wi-Fi" are trademarks of their respective owners.*

*Use Signalo only to locate your own devices, to find trackers that may be following you, and to analyse networks you are allowed to analyse.*
