# Vlasta's VPN for Android

Android companion app for [Vlasta's VPN](https://github.com/Wlczak/vlastas-vpn), built with Kotlin, Jetpack Compose, and the WireGuard Android tunnel library.

## How it works

Traffic follows this path:

```text
Android device → Vlasta's VPN backend → Mullvad relay → internet
```

The phone establishes a WireGuard tunnel to your backend's shared endpoint. The backend assigns the device to a connection group, which has its own Mullvad credential and selected relay. Devices can share a connection group.

Changing a group's location switches its upstream Mullvad relay on the backend; the phone keeps its WireGuard address and endpoint. Moving the phone to another group also keeps its address and endpoint. These changes are asynchronous and may drain existing traffic before completing. Group management is subject to account permissions and protections for other active users.

The Android flow is to:

1. Configure the backend URL and authenticate.
2. Generate and securely retain a device WireGuard private key locally, then register its public key with the backend.
3. Join or create a connection group with the desired Mullvad location.
4. Assemble a WireGuard configuration from the backend's server metadata, assigned device address, and local private key.
5. Request Android VPN permission, connect, and show tunnel and backend operation status.

Client private keys stay on the phone. Mullvad credentials and upstream routing are managed by the backend. The backend currently supports IPv4 forwarding only; the Android client needs to prevent IPv6 traffic from bypassing the tunnel.

## Development status

The Android catch-up implementation now includes the everyday phone-client workflows below. It targets the current backend resource API. Administrator workflows and management of other devices remain in the backend web interface.

| Increment | Implemented behavior |
| --- | --- |
| Foundation | Compose screens backed by ViewModel/StateFlow, repositories, current API models, and CI checks |
| Sign-in | Configurable backend URL; username/password exchanged for a personal bearer token |
| Enrollment | Local WireGuard key generation, encrypted persistence, public-key registration and duplicate-registration reconciliation |
| First connection | Reuse a matching ready connection or create one for the preferred location, configure WireGuard from server/device metadata, request VPN permission, connect/disconnect |
| Self-service | Search relays, inspect credential availability, create a connection, join/move/detach this phone |
| Shared management | Change location, start/retry, stop, delete and claim within backend permissions; track asynchronous progress |
| Lifecycle | Foreground notification with disconnect action, activity-independent tunnel ownership, token expiry and offline sign-out handling |

Implementation is not a claim of live Mullvad acceptance. The device/network checks below must pass against a configured deployment before treating this as a verified release.

## Use the app

1. Deploy the backend and use its web interface to create your account, configure registered Mullvad credentials and set the **Public client endpoint**.
2. Enter the backend origin in Android, such as `https://vpn.example.com`, and sign in with your existing account. Do not append `/api/v1/`.
3. Name and register this phone. Its private key is generated locally and never submitted to the backend.
4. Under **Preferred location**, choose **Any location**, a country, or a specific server. The chevron beside a country opens its server list.
5. Tap **Connect** and grant Android VPN permission. Notification permission is optional; Android still requires the foreground service.

The app saves the preference for this account and backend. It reuses a ready connection that matches the preference. If none matches and a credential is free, the app requests a connection to the selected server, a random relay in the selected country, or a German relay for **Any location**. Saving a new preference while connected tries to move this phone without changing other devices’ routes.

If the app cannot apply the preferred location, it opens **Shared connections**. From there you can use the management actions available to your account, then retry the preference.

Manually disconnecting, including from the VPN notification, detaches this phone from its group. A backend with `POST /devices/{id}/disconnect` queues deletion when no devices are assigned to that group. Older backends detach the phone and release unused groups through their normal idle cleanup.

The home screen shows the phone tunnel and its active relay. For backend readiness, operations, device controls and manual group management, open **Settings → Connection details**. Leaving a connection keeps the phone registered and its tunnel open, but removes its upstream route. A location change or device move keeps the phone's WireGuard key, address and endpoint.

The tunnel stays active with the screen closed. After reboot or process loss, open the app and connect manually. Always-on/lockdown integration, split tunneling and automatic restoration are not included. IPv6 is blocked while the IPv4 full tunnel is active; this is not a system-wide kill switch after disconnection.

## Authentication and local identity

The password and temporary session cookie are not persisted. A 90-day personal API token, device private key and enrollment metadata are encrypted using Android Keystore and stored atomically in the application's no-backup directory. Backup and device transfer are disabled. Reinstalling or losing local storage loses the private key; explicitly enroll a new identity and revoke the obsolete device in the web interface.

A missing/revoked device is never silently replaced. Enrollment is isolated by backend origin and account ID. Sign-out disconnects the tunnel, clears local authentication and attempts to revoke the app token; enrollment is retained for signing back into the same account. If offline revocation fails, revoke **Android companion** under personal tokens in the web interface. Token expiry requires sign-in again and leaves an already active tunnel intact.

Management requests use the underlying network so controls remain reachable during upstream failure or draining. Other phone traffic stays inside the VPN. Release builds require HTTPS; debug builds permit HTTP for emulator/LAN development. With the backend's loopback development listener, the standard Android emulator can use `http://10.0.2.2:8080`.

## Android design preview

Open [docs/mockup.html](docs/mockup.html) directly in a browser to try the VPN design. Use the **Scenario** and **Theme** selectors to preview connection states, first launch, and light and dark themes. In **Choose location**, select Any location or tap a country to prefer any server in that country. Use the chevron to see its individual servers.

Edit the mockup’s CSS and screen templates, then reload the browser. The preview uses the app’s Material 3 fallback palette and simulates shared connection reuse, the Germany fallback, and unavailable locations with sample data.

## Build and verification

Use JDK 25, the checked-in Gradle wrapper, and Android SDK Platform 37.0. Configure `ANDROID_HOME` or an untracked `local.properties` SDK path.

```sh
./gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest
# With a fresh emulator/test device connected:
./gradlew :app:connectedDebugAndroidTest
```

Local release builds are unsigned; the release workflow signs the production APK using repository secrets. Ordinary CI builds both variants, runs unit tests and lint, and compiles instrumentation tests. It does not claim live VPN verification.

Automated coverage includes session-to-token exchange, credential retention on transient failures, public-key-only registration, duplicate enrollment recovery, device revocation, profile isolation, operation contracts, conflict handling and configuration generation. Instrumentation scenarios target sign-in behavior, unavailable/unauthorized group controls, encrypted vault persistence/recovery, and an emulator-only synthetic tunnel lifecycle check. Use a fresh test installation: instrumentation must not run against a phone with a real enrolled identity.

Debug/release builds, unit tests, lint and instrumentation compilation pass. Runtime instrumentation remains unverified: the initial software-emulator attempt without hardware acceleration failed during Android boot before the app tests could start. Live Mullvad and dual-stack leak acceptance are also pending.

Before release, verify on Android 8 and the target Android version:

- Sign in, register once, restart the app and confirm the same device/key/address are reused. Exercise expired/revoked tokens, denied VPN permission and offline startup.
- Connect through a real configured group and fetch `https://ipv4.am.i.mullvad.net/json`; verify the expected country. Confirm native IPv6 cannot bypass the active tunnel on a dual-stack network.
- Close the screen, disconnect through the notification, switch Wi-Fi/mobile networks, revoke VPN permission, and let another VPN take over. Confirm the UI reconciles actual tunnel state.
- Create another group with a distinct upstream credential, switch relays during traffic and move this phone between groups. Confirm its address stays unchanged and the other group remains usable.
- Exercise activity-protection conflicts, failed upstream startup, backend restart, operation-response loss, group cleanup/deletion and device revocation. No mutation should replay automatically or silently allocate a replacement group.
- Reboot or stop the app process, then confirm a manual connection is required. Verify sign-out, offline token-revocation messaging and retained enrollment.

## Release APK pipeline

Publish a GitHub release with a tag matching `v*`, such as `v0.1.0` or `v1.2.3-beta.1`. The **Build release APK** workflow checks out that release's commit, runs unit tests and release lint, builds the production variant, signs and verifies a universal APK, and attaches it and its SHA-256 checksum to the same release. Publishing a prerelease also runs the workflow. Pushing a tag alone does not publish a release or start this workflow.

Configure these repository **Actions secrets** before publishing the first release:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release keystore (for example, encode it with `base64 -w 0 /secure/path/release.jks`) |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Signing key alias in the keystore |
| `ANDROID_KEY_PASSWORD` | Password for that key |

Use a permanent release keystore and retain a backup: subsequent APKs need the same signing identity to update existing installations. The workflow fails if any signing secret is missing; it never substitutes a debug key or publishes an unsigned APK. Android's [app-signing guide](https://developer.android.com/studio/publish/app-signing) explains creating and maintaining the key.

The APK's version name is the full release tag. Its version code is the release workflow's increasing run number; rerunning the same workflow run preserves that code. Local builds retain the default version unless `-PreleaseVersionName=...` and `-PreleaseVersionCode=...` are supplied.

Assets are named `vlastas-vpn-v0.1.0.apk` and `vlastas-vpn-v0.1.0.apk.sha256` for tag `v0.1.0`. Characters unsuitable for filenames, including tag slashes, are replaced with hyphens in the asset filename only. The same files are retained as a workflow artifact for seven days. Rerunning the workflow replaces its matching release assets using [GitHub CLI release upload](https://cli.github.com/manual/gh_release_upload). Uploads use the repository's built-in `GITHUB_TOKEN` with `contents: write`; no personal access token is required.

The app checks this repository's public GitHub releases when it enters the foreground, at most once every six hours per app process. Open **Settings** from the main screen to check manually or enable **Include prereleases**. The preference persists across restarts and defaults to stable releases only. Changing it immediately checks the selected channel. No GitHub token or backend sign-in is needed. Release checks use GitHub's [public releases API](https://docs.github.com/en/rest/releases/releases#list-releases) over the phone's normal network routing.

The updater selects the highest newer SemVer tag with an uploaded universal APK and matching checksum, excluding drafts and incomplete uploads. Use tags such as `v1.2.3` or `v1.3.0-beta.1`; other tag formats are not offered by the updater. Switching back to stable never downgrades an installed prerelease. A new release must also have a higher Android version code than the installed app.

An available update is indicated beside **Settings**. Choose **Download update**, then **Install update**. The app verifies the SHA-256 checksum, package ID, release version, signing identity, and increasing version code before handing the APK to Android through a scoped [FileProvider](https://developer.android.com/reference/androidx/core/content/FileProvider). Android requires the user's installation approval and may ask them to allow installs from this app. Installation is not silent. Debug builds cannot install production updates over a different signing key; begin with a signed GitHub release to use in-place updates. Downloads stay in private cache and failed downloads are deleted.

## Backend integration

The backend is developed separately. See its [setup instructions](https://github.com/Wlczak/vlastas-vpn#run), [API reference](https://github.com/Wlczak/vlastas-vpn/blob/main/docs/API.md), and [account and permission model](https://github.com/Wlczak/vlastas-vpn/blob/main/docs/ACCOUNTS.md).

The current API models servers, locations, devices, connection groups, and operations. Management requests require a session or personal bearer token. The Android app uses `/server`, `/devices`, `/groups`, `/locations`, `/credential-pool`, `/operations` and `/auth/*`; it no longer uses the compatibility location endpoints. Mutations returning `202` are tracked as operations and reconciled with current resource state rather than treated as immediate success.

Backend group status `connected` means its local upstream stack has started; it does not prove a successful Mullvad handshake or working internet access. End-to-end verification is described in the backend's [acceptance checks](https://github.com/Wlczak/vlastas-vpn/blob/main/docs/ACCEPTANCE.md).
