# FARES BLUR — Architecture

## Layers

```
┌──────────────────────────────────────────────────────────────────────┐
│ Presentation      Jetpack Compose · Material 3 · single AppViewModel │
├──────────────────────────────────────────────────────────────────────┤
│ Coordination      ProtectionServiceManager · ProtectionRuntime       │
│                   (real health, never optimistic)                    │
├──────────────────────────────────────────────────────────────────────┤
│ Protection        VisionEngine · ProtectionPolicy · ShieldStateMachine│
│                   DomainBlocklist · DnsFilter · SearchQueryClassifier │
│                   BlocklistRepository · EventRepository               │
├──────────────────────────────────────────────────────────────────────┤
│ Android           MediaProjection/VirtualDisplay · AccessibilityService│
│                   VpnService (tun) · WorkManager · Room · DataStore    │
└──────────────────────────────────────────────────────────────────────┘
```

## Data flow: a frame

1. `ScreenMonitorService` owns a foreground service of type `mediaProjection` (started **before**
   `getMediaProjection`, which API 34 requires).
2. `VirtualDisplay` mirrors the screen at half resolution into an `ImageReader`
   (`RGBA_8888`, 2 buffers).
3. `onImageAvailable`: throttle check → 16×16 luma sample → black-frame test (FLAG_SECURE) →
   `VisionEngine.classify(bitmap)`.
4. `ProtectionPolicy.decide(result)` compares confidence against the effective threshold
   (scaled by 0.72 when the baseline engine is active) and returns
   `NONE | COVER_REGION | COVER_FULL | BLOCK`.
5. `ShieldStateMachine.update(decision, now)` implements hold/flicker/suppression semantics.
6. `OverlayBridge` → `FaresAccessibilityService` → `OverlayWindows` (a single
   `TYPE_ACCESSIBILITY_OVERLAY` window, mutated, never re-created per frame).
7. `EventRepository.record(...)` persists a privacy-safe row; the bitmap is recycled.

Every step reports into `ProtectionRuntime`, so the UI reads one source of truth.

## Data flow: a DNS question

1. `FaresVpnService` builds a tun with `/32` routes for `1.1.1.1` and `1.0.0.1` only, plus
   `addDisallowedApplication(own package)`.
2. `IpPacket.parseUdp` extracts the datagram; port 53 only.
3. `DnsPacket.parseQuery` decodes the question.
4. `DnsFilter.evaluate(domain)`:
   * blocklist match → `0.0.0.0` (A) / `NXDOMAIN` (other types),
   * SafeSearch host → `CNAME` to the restricted frontend + `A` record,
   * otherwise relay.
5. Relay uses a `DatagramSocket` passed through `VpnService.protect()` so it cannot loop back
   into our own tun.
6. `IpPacket.buildUdpResponse` re-wraps the answer (checksum + swapped addresses/ports).

## Why the registry requires a probe

Android exposes no API to ask an app whether it is capturable. `CaptureProbeSession` samples up
to 14 frames over ≤9 s while the app is in the foreground and computes the near-black ratio:

* `>= 0.85` → `BLOCKED` (the app emits protected frames),
* `>= 6` samples and below that ratio → `CAPTURABLE`,
* otherwise `UNKNOWN`.

Only `CAPTURABLE` upgrades the UI from "Unverified/Partial" to a verified level; `BLOCKED`
downgrades it to `NONE` with the reason shown.

## State ownership

| State | Owner | Persistence |
|---|---|---|
| Protection settings | `SettingsRepository` | DataStore + Keystore AES-GCM for custom domains |
| Layer health, foreground app, frames analysed | `ProtectionRuntime` | in-memory (truth for this process) |
| Events, probe results | `EventRepository` | Room |
| Blocklist | `BlocklistRepository` | assets seed + `filesDir` cache + settings |
| Probe verdicts | `EventRepository` → `ProtectionRuntime` cache on start | Room |

`ProtectionRuntime` is deliberately **not** persisted: health is only meaningful while a process
is actually running the service. A restart therefore shows `PERMISSION_MISSING` /
`consent_required` instead of a stale green light.

## Threading

* Frame reading: dedicated `HandlerThread` (`fares-frames`).
* Inference: `Dispatchers.Default` behind an `AtomicBoolean` gate — frames are dropped rather
  than queued, which keeps latency and memory flat.
* DNS: 4-entry relay pool, `protect()`ed sockets, 3 s timeout with a secondary resolver retry.
* UI: `StateFlow` + `collectAsStateWithLifecycle`-style collection in Compose.

## Dependency injection

Manual container (`ServiceContainer`) held by `FaresBlurApp`. Services obtain it through the
application, so there is exactly one database, one engine and one runtime per process. No
service constructs its own dependencies.

## Single view model

Because protection is one continuous state machine, the UI uses a single `AppViewModel` rather
than per-screen view models that would each have to re-derive the same state. Screens are
stateless composables receiving data + lambdas.
