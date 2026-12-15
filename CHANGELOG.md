# Changelog

All notable changes to Signalo are documented here. The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project uses [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [1.4.1] - 2026-12-15

### Added
- **Open-source licenses:** Settings → About shows the licenses of all libraries in the app. They are included in the APK, so this works offline.

## [1.4.0] - 2026-12-14

### Added
- **Floor and ceiling:** up and down are known from gravity, so with the estimated distance Signalo knows how far below or above you a source in the same room can be (at 3 m at most about 30° below). The 3D elevation is kept within that range up to 5 m; the worst 10 % of elevation errors drop from 32° to 25° in simulation.
- The precision view says when another turn would sharpen the direction (each turn averages more packets) and reminds you to hold the phone close to your chest, where your body shadows the signal more and the direction gets sharper.

## [1.3.0] - 2026-12-14

### Changed
- **More accurate direction:** the direction is now fitted over all measurements (robust least squares) instead of averaging the strongest sectors. In a simulation with realistic noise the median error dropped from 20° to 12° (one turn) and to 9° with 3D measuring; outliers (90 % error) from 56° to 34°.
- **The precision view uses 3D measuring:** a button in the precision card switches it on; the arrow then uses the more certain of the 2D and 3D estimates, shows *above/below you*, tilts with the elevation and has a height scale.
- The precision view shows how certain the direction is (±°, as a shaded fan behind the arrow). "Straight ahead" and the success haptics widen with that uncertainty, so a rough estimate doesn't make you hunt for a 15° window.

## [1.2.0] - 2026-12-14

### Added
- **3D measuring:** aim the phone up, down and around; a rotatable sphere shows the signal per direction and the estimated direction including whether the source is above or below you.
- **Best hold:** Signalo detects whether the phone is held flat or upright, in portrait or landscape, compares the signal of each hold facing the same direction and recommends the best one for your phone (e.g. *flat, landscape: about 6 dB stronger*). Direction finding is corrected for the difference.

### Fixed
- The direction was 90° off when the phone was held in landscape, and the compass became unstable with the phone held upright. The facing direction is now correct in every hold.

## [1.1.0] - 2026-12-14

### Added
- **Precision-style locating:** a large arrow points to the source, the distance is shown in large type, the card turns green while you face the source and shows *Here* when you reach it.
- **Precision haptics** (new default vibration pattern): taps that speed up as you get closer, a firmer tap while you face the source and a rising confirmation on arrival. Alternatively a smooth **sine-wave** vibration or the previous Geiger pulses (*Settings → Locate → Vibration pattern*).
- **Continuous direction finding:** the direction is measured all the time while you hold the phone and turn; older measurements fade out, so the arrow follows you as you walk.
- Illustration of how to hold the phone while turning.
- **Introduction on first start** with the permissions, location/Bluetooth status and how to turn off Wi-Fi scan throttling. It can be shown again from the settings.
- **Faster Wi-Fi while locating without developer options:** the connected network is measured every second and Wi-Fi RTT access points several times per second, independent of Android's scan limit. RTT now also provides the distance in Locate.
- French, Spanish, Italian and Dutch translations.
- README section on why Bluetooth locating can't match the iPhone's UWB precision finding.

### Changed
- Wi-Fi scans are spaced evenly every 30 s within Android's limit of 4 per 2 minutes instead of being used up in a burst, and results of scans by other apps are read every few seconds.
- Releases are signed with a private key stored as GitHub secrets. **Uninstall 1.0.0 once before installing 1.1.0.**
- License terms clarified: free for private and noncommercial use with attribution, commercial use is not permitted.

### Fixed
- Locating a cell (LTE/5G…) received no measurements.
- Proximity, sound and vibration levels for cells now account for their much lower signal levels; the distance comes from the timing advance.

## [1.0.0] - 2026-12-14

First release.

### Added
- **Bluetooth:** continuous BLE scan of all advertisements (including extended advertising on supported phones) and optional Bluetooth Classic discovery.
  - Recognises **AirTags and other Find My devices** (with *separated from owner* / *near owner* state and battery level), **Samsung SmartTag**, **Tile**, **Chipolo**, **Google Find My Device trackers**, iBeacon, Eddystone (UID/URL/TLM/EID), AirPods/Beats, iPhones/Macs (Continuity), Google Fast Pair, Microsoft Swift Pair/CDP and Exposure Notification.
  - Warning when trackers separated from their owner are nearby.
  - Decoded advertising data: flags, services, manufacturer and service data, appearance, TX power, raw bytes.
- **Wi-Fi:** every access point with SSID/BSSID, channel, band (2.4/5/6 GHz), channel width, Wi-Fi generation, signal history and channel spectrum chart.
  - Security details from the beacon: WPA/WPA2/WPA3/Enterprise/OWE, RSN ciphers, key management (AKM), protected management frames, SAE hash-to-element, WPS state and the **router's manufacturer, model and serial number** from WPS.
  - BSS load (connected clients, channel utilisation), country, MIMO streams, data rates, DTIM, 802.11k/v/r roaming, Hotspot 2.0, Wi-Fi 7 multi-link.
  - **Wi-Fi RTT** (802.11mc) distance measurement to supporting access points.
  - Details of the current connection (link speed, frequency, IP address).
- **Cellular:** serving and neighbour cells for GSM, UMTS, LTE and 5G NR (including NSA), with cell ID, eNodeB/sector, PCI, TAC, (E/NR-)ARFCN, band and frequency, RSRP/RSRQ/SINR and distance from the timing advance.
- **GNSS:** all satellites of GPS, GLONASS, Galileo, BeiDou, QZSS, SBAS and NavIC with signal strength, frequency band and sky view; position, accuracy, altitude and speed.
- **Locate:** track any Bluetooth device, access point or cell.
  - Filtered signal strength, distance estimate, *warmer/colder* trend and a Geiger counter sound.
  - **Direction finding** by turning around with the phone (body shadow + compass).
  - **Position estimate** of the transmitter from walking around (GPS + path loss model), openable in any maps app.
- **Haptic locating:** vibration pulses that get faster and stronger as the signal improves, a double pulse on a new best signal and a triple tick when the phone points at the measured direction.
- **Settings** for every tab: Bluetooth scan mode, signal filters, how long devices stay listed, distance model, cellular refresh, signal smoothing, Geiger volume, vibration, units, start screen and CSV separator.
- **Customisable design:** six colour themes or wallpaper colours (Material You), light/dark/system, pure black for OLED screens, corner rounding and text size.
- CSV export of Bluetooth and Wi-Fi scans.
- English and German, following the system language (per-app language on Android 13+).
- License: [PolyForm Noncommercial 1.0.0](LICENSE.md). Commercial use requires a prior agreement, see [COMMERCIAL.md](COMMERCIAL.md).

[Unreleased]: ../../compare/v1.4.1...HEAD
[1.4.1]: ../../compare/v1.4.0...v1.4.1
[1.4.0]: ../../compare/v1.3.0...v1.4.0
[1.3.0]: ../../compare/v1.2.0...v1.3.0
[1.2.0]: ../../compare/v1.1.0...v1.2.0
[1.1.0]: ../../compare/v1.0.0...v1.1.0
[1.0.0]: ../../releases/tag/v1.0.0
