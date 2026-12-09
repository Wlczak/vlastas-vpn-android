# Vlasta's VPN for Android

Android companion app for [Vlasta's VPN](https://github.com/Wlczak/vlastas-vpn), built with Kotlin, Jetpack Compose, and the WireGuard Android tunnel library.

## How it works

Traffic follows this path:

```text
Android device → Vlasta's VPN backend → Mullvad relay → internet
```

The phone establishes a WireGuard tunnel to your backend's shared endpoint. The backend assigns the device to a connection group, which has its own Mullvad credential and selected relay. Devices can share a connection group.

Changing a group's location switches its upstream Mullvad relay on the backend; the phone keeps its WireGuard address and endpoint. Moving the phone to another group also keeps its address and endpoint. These changes are asynchronous and may drain existing traffic before completing. Group management is subject to account permissions and protections for other active users.

The intended Android flow is to:

1. Configure the backend URL and authenticate.
2. Generate and securely retain a device WireGuard private key locally, then register its public key with the backend.
3. Join or create a connection group with the desired Mullvad location.
4. Assemble a WireGuard configuration from the backend's server metadata, assigned device address, and local private key.
5. Request Android VPN permission, connect, and show tunnel and backend operation status.

Client private keys stay on the phone. Mullvad credentials and upstream routing are managed by the backend. The backend currently supports IPv4 forwarding only; the Android client needs to prevent IPv6 traffic from bypassing the tunnel.

## Development status

This is an early, unfinished prototype. The backend has progressed beyond the Android integration, and its documentation currently lists the Android project as on hold. The current Android source contains incomplete Kotlin statements and is not ready for an end-to-end connection.

| Area | Status |
| --- | --- |
| Location catalog and picker | Implemented against the legacy location-list endpoint, with country filtering and loading/error states |
| Selected location | Temporary UI state exists; durable local storage and backend updates are unfinished |
| WireGuard tunnel | Android permission flow and connect/disconnect wrapper exist; configuration still contains empty keys and endpoint |
| Authentication and device enrollment | Not implemented |
| Connection groups and asynchronous operations | Not implemented |
| Tests | Generated example tests only |

The API URL is currently hardcoded to `http://192.168.0.105:8080/api/v1/`, with HTTP allowed for that address in debug builds. It needs to become configurable for use with another deployment.

## MVP remaining work

- [ ] Configure the backend URL and implement authentication.
- [ ] Adapt location fetching to the authenticated backend API.
- [ ] Generate and securely persist the local device key; register and retain the device identity.
- [ ] List, join, and create connection groups within the user's permissions.
- [ ] Persist selection and handle group location changes and device moves through asynchronous operations.
- [ ] Assemble a real client configuration and connect/disconnect reliably.
- [ ] Show tunnel state separately from backend group state and operation progress.
- [ ] Handle IPv6 so traffic cannot bypass the IPv4 tunnel.
- [ ] Verify the complete connection flow against a running backend.

## Backend integration

The backend is developed separately. See its [setup instructions](https://github.com/Wlczak/vlastas-vpn#run), [API reference](https://github.com/Wlczak/vlastas-vpn/blob/main/docs/API.md), and [account and permission model](https://github.com/Wlczak/vlastas-vpn/blob/main/docs/ACCOUNTS.md).

The current API models servers, locations, devices, connection groups, and operations. Management requests require a session or personal bearer token. The Android prototype uses the compatibility routes `getLocationList` and an unfinished `setLocation` call; these also require authentication. `setLocation` now returns an asynchronous operation, rather than a relay object, and requires a group ID unless exactly one group exists. New integration should use the current resource API.

Backend group status `connected` means its local upstream stack has started; it does not prove a successful Mullvad handshake or working internet access. End-to-end verification is described in the backend's [acceptance checks](https://github.com/Wlczak/vlastas-vpn/blob/main/docs/ACCEPTANCE.md).

## Catch-up progress

- Step 1: buildable Compose/ViewModel foundation and current API contracts; placeholder connection disabled.
- Step 2: encrypted sign-in and persistent bearer authentication.
- Step 3: local device enrollment, reconciliation and joining ready connections.
- Step 4: foreground WireGuard tunnel with manual connect/disconnect and IPv6 blocking.
- Step 5: relay search, connection creation and device switching.
- Step 6: permission-aware shared connection management and asynchronous operation progress.
