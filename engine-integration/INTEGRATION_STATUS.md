# OpenVPN engine integration work log

## Pinned upstream
- Project: https://github.com/schwabe/ics-openvpn
- Version: v0.7.60
- License: GPL-2.0 with the upstream additional terms and notices in `doc/LICENSE.txt`

## Repository audit (2026-12-29)
The current `app` module is an independent Android application. Its `VpnTunnelService` is a fail-closed placeholder and does not start an OpenVPN core. The existing workflow builds the TV browser APK and, separately, builds the upstream OpenVPN application as a validation artifact. The latter is **not** an embedded engine and must not be described as an integrated app.

The upstream v0.7.60 engine is not a drop-in Gradle dependency:
- `main` is an Android application module, not an Android library.
- Its VPN service, profile model, JNI bindings, generated SWIG sources, CMake project, assets, resources, and manifest components are coupled.
- Its OpenVPN 3 build generates JNI bindings with SWIG and compiles native code through CMake/NDK.
- Simply copying the upstream APK, adding its AAR (none is published by this project), or merging only its native libraries does not integrate the service and profile lifecycle.

## Required implementation sequence
1. Vendor or pin the complete upstream source and preserve its GPL notices and source-offer obligations.
2. Refactor the upstream engine module into an embeddable Android library (or merge it into the TV application module) while retaining its JNI generation, CMake build, assets, and required resources.
3. Merge the upstream VPN service, foreground-service declarations, notification channel, profile storage, and permission flow into the TV app manifest/application.
4. Replace `VpnTunnelService` with a thin adapter that imports the selected VPNGate `.ovpn` profile into the embedded engine and starts/stops the engine using its supported internal API. Do not use the external package `de.blinkt.openvpn`.
5. Restrict native outputs to `arm64-v8a`; retain targetSdk 34 and minSdk 26 for the TV app.
6. Verify on-device: VPN permission prompt, connected/disconnected state, traffic through TUN, public IP change, DNS behavior, reconnect, and TV D-pad navigation.

## Acceptance criteria
A build is not a completed standalone VPN unless the resulting single APK contains the OpenVPN JNI/native engine and its service/profile implementation, installs without the separate OpenVPN app, and passes a real VPN traffic test. A successful Gradle build alone is insufficient.

## Current status
Audit and integration plan committed. No claim of a completed engine integration is made by this document.
