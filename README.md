# AnalyticsGuard — On-Device Privacy-Preserving Network Layer

AnalyticsGuard is a production-ready Android application that operates as an on-device MITM (Man-in-the-Middle) privacy layer. It uses Android's `VpnService` to intercept analytics network traffic, decrypts HTTPS payloads via a local proxy with dynamic TLS termination, and strips or transforms PII (Personally Identifiable Information) before forwarding data to analytics endpoints.

## Architecture

The project is decomposed into four modular Gradle components:

```
:app                         — Application shell, UI, ViewModel, BroadcastReceiver
:core:network                — VpnService, TUN interface loop, IP header parsing, packet multiplexing
:core:proxy                  — Embedded HTTPS proxy, TLS terminator, Fail-Open resiliency engine
:core:privacy                — Rule-driven PII transformation engine (mask/tokenize/redact/hash)
:core:database               — Room persistence layer for domains, rule sets, and audit logs
```

## Build Steps

### Prerequisites

| Tool        | Version   |
|-------------|-----------|
| Android SDK | 34        |
| Build Tools | 34.0.0    |
| JDK         | 17        |
| Kotlin      | 1.9.22    |
| Gradle      | 8.2+      |

### Build

```bash
# Clone the repository
git clone <repo-url>
cd AnalyticsGuard

# Build debug APK
./gradlew :app:assembleDebug

# Build release APK
./gradlew :app:assembleRelease

# Run lint checks
./gradlew lint

# Run unit tests
./gradlew test
```

### Install

```bash
# Install debug APK on connected device
adb install -r app/build/outputs/apk/debug/app-debug.apk

# View logs
adb logcat -s PrivacyProxyVpnService:T PacketMultiplexer:T PrivacyTransformer:T
```

## Deployment Mechanics

### 1. VPN Service Activation

1. Open the AnalyticsGuard app.
2. Tap **"Start Protection"**.
3. Accept the VPN configuration dialog.
4. The service runs as a **high-priority Foreground Service** with an ongoing notification.

### 2. Traffic Interception Flow

```
App → VpnService (TUN fd) → PacketMultiplexer → Embedded Proxy → TLS Terminator → PrivacyTransformer → Outbound
                                                      │                    │
                                                      └── Fail-Open ──────┘
                                                    (passthrough on failure)
```

| Step | Component | Action |
|------|-----------|--------|
| 1 | `VpnService` | Routes all device traffic through TUN interface |
| 2 | `IpHeader` | Parses IPv4 headers, identifies TCP/UDP |
| 3 | `PacketMultiplexer` | Routes to local proxy or forwards raw |
| 4 | `EmbeddedProxyServer` | Accepts connections on `127.0.0.1:8443` |
| 5 | `TlsTerminator` | Terminates TLS using dynamically-generated certificates |
| 6 | `PrivacyTransformerEngine` | Parses JSON/form payloads, strips PII per domain rules |
| 7 | Outbound | Forwards transformed payload to analytics endpoint |

### 3. Fail-Open Resilience

If TLS termination fails (e.g., due to SSL pinning or unrooted environment constraints), the **Fail-Open engine** records the failure and seamlessly passes the encrypted traffic through without disrupting connectivity. After N consecutive failures on the same domain, a circuit breaker permanently bypasses TLS termination for that domain.

## HTTPS Configuration Workarounds

### Option A: Install the AnalyticsGuard Root CA (Recommended for Rooted Devices)

```bash
# Push CA certificate to device
adb push app/src/main/res/raw/ag_ca.crt /sdcard/

# Install as system CA (requires root)
adb root
adb shell mount -o rw,remount /system
adb shell cp /sdcard/ag_ca.crt /system/etc/security/cacerts/
adb shell chmod 644 /system/etc/security/cacerts/ag_ca.crt
adb reboot
```

### Option B: User-Installed CA (Android 7+ — Limited Scope)

```bash
# Settings → Security → Encryption & credentials → Install a certificate
# Select ag_ca.crt from device storage
```
> **Note:** Android 7+ does not trust user CAs for apps targeting API 24+ unless the app declares `networkSecurityConfig` with `user` trust-anchors (already configured in this project).

### Option C: Rooted Device — Patch Target App

Use [Frida](https://frida.re) or [Objection](https://github.com/sensepost/objection) to disable SSL pinning in specific apps:

```bash
# Using Frida
frida -U -f com.target.app -l ssl_pinning_bypass.js --no-pause

# Using Objection
objection -g com.target.app explore
android sslpinning disable
```

### Option D: No Root, No Patch — Fail-Open Mode

The app works without any certificate installation. Traffic that cannot be intercepted will pass through unmodified (Fail-Open). Only analytics traffic that permits TLS interception will be transformed.

## Configuration

### Domain Rule Matrix

Rules can be updated via the Room database at runtime. The bundled default rules cover:

| Domain | Fields | Action |
|--------|--------|--------|
| `google-analytics.com` | `cid`, `uid`, `dl`, `dr`, `_ga` | Tokenize / Mask |
| `app-measurement.com` | `app_instance_id`, `ad_uid` | Tokenize / Redact |
| `doubleclick.net` | All | Block |
| `*` | `client_id`, `user_id`, `email`, `phone`, `device_id`, `ip`, `fingerprint`, `advertising_id` | Mask / Tokenize / Redact / Hash |

### Transform Actions

| Action | Description | Example |
|--------|-------------|---------|
| `MASK` | Partially obscures value | `jo**@example.com` |
| `TOKENIZE` | Replaces with deterministic token | `user_1000001@example.com` |
| `REDACT` | Removes value entirely | `[REDACTED]` |
| `HASH` | SHA-256 truncated hash | `a1b2c3d4e5f6g7h8` |

## Audit Logging

All interception events, errors, and transformations are logged to a local Room database:

```sql
SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 20;
```

Log entries include: timestamp, domain, context, severity (INFO/WARNING/CRITICAL), message, fields transformed, and payload size.

## Testing

```bash
# Run unit tests
./gradlew test

# Run instrumented tests
./gradlew connectedAndroidTest
```

## Security Notes

- This app is intended for **privacy research and personal use**.
- Intercepting TLS traffic may violate terms of service of third-party services.
- User-installed CA certificates are not trusted by default on Android 7+.
- The app does not exfiltrate data; all processing happens on-device.
- Audit logs are stored locally and are never transmitted.

## License

MIT License — See LICENSE file for details.

---

**Disclaimer:** This project is for educational and research purposes only. Users are responsible for complying with applicable laws and regulations in their jurisdiction.
