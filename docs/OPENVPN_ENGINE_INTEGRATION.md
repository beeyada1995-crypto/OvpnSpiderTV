# Standalone OpenVPN engine integration

Status: integration branch created from main. This document records verified blockers before changing runtime behavior.

## Current application facts

- `VpnGateRepository` and the TV UI provide VPNGate server discovery/listing.
- The current profile action exports an `.ovpn` profile to the external package `de.blinkt.openvpn`.
- `VpnTunnelService` is only a lifecycle shell: it immediately stops and does not start an OpenVPN core.
- The current manifest does not declare a `VpnService` component or the `BIND_VPN_SERVICE` service intent.
- Therefore the current APK is not a standalone VPN client and must not display a successful connected state.

## Engine integration decision

Use the complete GPL-licensed OpenVPN for Android application source as the engine reference/base, not a Maven dependency. Its upstream README explicitly states that the project is an Android application, not a reusable library. The upstream build also relies on native build components and submodules.

Upstream: https://github.com/schwabe/ics-openvpn

## Required implementation sequence

1. Bring in the complete upstream app source and its submodules, preserving all license and third-party notices.
2. Build the unmodified upstream app in CI for `arm64-v8a` first; record the exact upstream revision and successful artifact.
3. Integrate the existing VPNGate repository into that app's profile/import model, replacing the external-app handoff.
4. Add TV-first server selection and D-pad navigation without removing the upstream VPN service lifecycle, JNI/native engine, notification, or permission flow.
5. Verify on a physical Android TV box: permission approval, connect, disconnect, reconnect, process restart, and public-IP change.
6. Publish source and reproducible build instructions under the applicable GPL terms.

## Acceptance criteria

- One APK contains the VPNGate browser/UI and the actual OpenVPN engine.
- No external OpenVPN app is required.
- The UI reports Connected only after the engine reports a real connected state.
- Disconnect stops the tunnel and restores the original route.
- Public IP changes to the selected VPN endpoint during a successful connection.
- ARM64 Android TV remote navigation works.

## Explicit non-claim

Creating this branch does not mean the engine has been integrated or that a standalone APK exists. Do not distribute the existing debug APK as the requested final product.
