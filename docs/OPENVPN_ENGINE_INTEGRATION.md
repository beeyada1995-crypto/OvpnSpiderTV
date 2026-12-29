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


## Verified upstream inspection (2026-12-29)

- Upstream repository default branch: `master`.
- Inspected upstream commit: `d1067952cf19a711cbc1e96d88f66277acdb23c6`.
- The upstream project is a multi-module Android application (`:main`, `:tlsexternalcertprovider`, `:remoteExample`), not an AAR dependency.
- The native build includes OpenVPN C/C++ sources and JNI integration under `main/src/main/cpp`.
- Required Git submodules include OpenVPN, OpenSSL, OpenVPN 3, mbedTLS, Asio, LZ4, and fmt.
- The upstream manifest registers `de.blinkt.openvpn.core.OpenVPNService` with `android.permission.BIND_VPN_SERVICE` and the `android.net.VpnService` intent action. This is the real service lifecycle that must be retained; the current app's placeholder service cannot replace it.
- Upstream's README states the project is not a library and requires downstream projects using its code to publish their source under its GPL terms.

## CI checkpoint

- Integration-branch CI run `52425973165` completed successfully for commit `15888ff94d1faab3483b944088a3d4c5d5e5e7b9`.
- This validates the existing app's ARM64 debug build pipeline only. It does **not** validate or contain the OpenVPN engine.
- Next implementation checkpoint: import the upstream project with all submodules, pin the upstream revision above, build its native engine in CI, then port VPNGate discovery into the upstream profile model. Do not claim a standalone release until that combined build and device tests pass.
