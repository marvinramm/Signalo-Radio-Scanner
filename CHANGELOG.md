# Changelog

All notable changes to Signalo are documented here. The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project uses [Semantic Versioning](https://semver.org/).

## [Unreleased]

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

[Unreleased]: ../../compare/v1.0.0...HEAD
[1.0.0]: ../../releases/tag/v1.0.0
