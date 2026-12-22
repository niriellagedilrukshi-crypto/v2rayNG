# NexVPN

NexVPN is a simple VPN client for Android (Sinhala + English): tap
Config Update to get configs, choose a network, tap the power button
to connect. No server list to manage, no manual config editing.

Download the latest NexVPN release here:

https://github.com/niriellagedilrukshi-crypto/v2rayNG/releases

## About this fork

NexVPN is a fork of [v2rayNG](https://github.com/2dust/v2rayNG)
(GPL-3.0), keeping its engine (Xray core / v2fly core), VPN service
and config handling, with a simplified NexVPN user interface on top.
All credit for the underlying client goes to the v2rayNG project and
its contributors; NexVPN does not claim original authorship of that
code. This repository is the published source for NexVPN builds, as
the GPL requires.

Work happens on the `sevennet-ui` branch. See `SPEC.md` for the
product decisions and build/release process. APKs are built and
release-signed by GitHub Actions (`.github/workflows/debug-apk.yml`);
the signing key is never committed to this repository.

## Development guide

- The Android project under the `V2rayNG` folder can be compiled
  directly in Android Studio, or using the Gradle wrapper. The core
  inside the aar may be outdated.
- The aar can be compiled from the Golang project
  [AndroidLibV2rayLite](https://github.com/2dust/AndroidLibV2rayLite)
  or [AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite).
- Geoip/geosite data files live in
  `Android/data/com.nexvpn.app/files/assets` (path may differ per
  device).

## License

GPL-3.0, same as upstream v2rayNG. See `LICENSE`.
