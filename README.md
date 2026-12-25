# FARES BLUR

**Protect Your Eyes. Control What You See.**

FARES BLUR is a native Android content-protection application. It analyses what is visible on
your screen **on-device**, covers explicit imagery inside supported social apps and browsers,
classifies Arabic/English search queries locally, and blocks adult domains at the DNS layer.

This repository is a complete, buildable Android Studio project (Kotlin + Jetpack Compose).

---

## Read this first: what is actually possible on Android

Android deliberately prevents apps from reading each other's content. Any product that claims
"automatic blur in every app, guaranteed" is lying. FARES BLUR implements the strongest
legitimate mechanisms that exist, and states exactly where they stop.

| Capability | Mechanism used | Status |
|---|---|---|
| Full-screen blur / cover over other apps | `AccessibilityService` → `TYPE_ACCESSIBILITY_OVERLAY` | **Real, works** (requires the user to enable the service) |
| Screen content analysis | `MediaProjection` + `VirtualDisplay` + `ImageReader` | **Real**, but: per-session system consent, and apps that set `FLAG_SECURE` return black frames |
| Region blur | Region derived from the analysed frame, drawn by the overlay | **Real** for regions the detector can localise; otherwise full-screen cover |
| Optical blur of another app's pixels | — | **Impossible** on Android. We occlude instead; "blur intensity" = occlusion opacity/feather |
| Adult-domain blocking | Local `VpnService` DNS filter (blocked → `0.0.0.0`/NXDOMAIN) | **Real**, limited to DNS (see below) |
| SafeSearch | DNS CNAME redirect to Google/Bing restricted frontends | **Real** for Google/Bing/YouTube only |
| Search-query classification | Accessibility text on editable fields in supported browsers | **Real but partial** — depends on the browser exposing the field |
| Custom blocking page for a website | Overlay notice on detected blocked URL text in a browser | **Partial** — DNS blocking itself cannot render a page |
| Reading the UI hierarchy of other apps (DOM, captions, post text) | — | **Not done** (would require broad accessibility scraping; refused by design) |
| Detection before first exposure | — | **Not guaranteed**: capture is sampled, so the first frames of a scene can be visible |

### The vision engine, honestly

A trained NSFW classifier is **not** vendored in this repository (binary size + model licence).
Out of the box the app runs **FARES Vision Baseline**, a deterministic image-analysis engine
(skin-tone/YCbCr statistics, connected-component structure, lighting and texture checks). It:

* performs **real** pixel maths — never random or simulated output,
* reports `trainedModel = false` everywhere in the UI,
* **caps its own confidence at 0.62** and the policy layer scales thresholds by 0.72 so the cap
  is stated, not hidden,
* is biased by skin tone and lighting (a documented weakness of colour-threshold methods),
* never emits `SEXUAL_CONTENT`, because context cannot be inferred from colour statistics.

Drop a compatible `.tflite` model into `app/src/main/assets/models/` and the app automatically
uses it instead (see [docs/MODEL.md](docs/MODEL.md)). The UI then shows "TensorFlow Lite model"
and model-scale thresholds apply.

---

## Feature overview

**Cross-App Social Media Protection Engine** — a per-app compatibility registry with real
capability flags for Facebook, Instagram, TikTok, Snapchat, X, Reddit, Pinterest, Threads,
Telegram, WhatsApp, Messenger, Discord, YouTube/Shorts, Chrome, Firefox, Edge, Opera, Brave,
Samsung Internet and Vivaldi. Every entry lists supported features, limitations, and requires a
**runtime capture probe** before the UI shows a verified level (a probe detects `FLAG_SECURE`
apps by sampling frames and measuring near-uniform black output).

**FARES VISION AI** — on-device classification into `SAFE`, `SUGGESTIVE`, `PARTIAL_NUDITY`,
`EXPLICIT_NUDITY`, `SEXUAL_CONTENT` with a confidence score and a localisation region.

**Automatic smart blur** — a single overlay window (never re-created per frame), hold time to
prevent flicker, temporary cover for uncertain frames, auto-clear after safe frames, 10-second
user "reveal" window, adjustable intensity.

**FARES VIDEO GUARD** — adaptive frame sampling: interval stretched by thermal status, power
save and low battery; halved while something unsafe is on screen; near-black frames skip
inference entirely; scene-change estimation separates image vs video events.

**FARES SAFE WEB** — DNS filtering through a local `VpnService` that routes **only** the two
upstream resolver addresses, answers blocked names locally, relays everything else over a
protected socket, detects SafeSearch targets, and blocks common encrypted-DNS endpoints to
resist bypass. The APK bundles a **39-domain curated seed** (enough to prove the path works on a
fresh install); the full list is fetched on demand (`Settings → Web → Update blocklist`) or at
build time with `tools/fetch_blocklist.sh`, and the Web screen always shows the live entry count.
A DNS block is a hard wall for a domain, but it cannot see paths, in-app browsers, or content
served from an allowed domain. Arabic + English search classification with normalisation (diacritics, alef/yaa
folding, leetspeak, repeated characters) and safe-context damping.

**Protection Service Manager** — every layer (image, video, screen, web, search, overlay, AI)
reports its own health; a failed layer is shown as failed, with the reason, and never masked by
another layer's success.

**UI** — AMOLED `#080A0E` + electric-blue `#0878FF` identity, glassmorphism cards, micro
animations, full Arabic RTL / English LTR with an in-app language switch, seven screens plus
splash/onboarding/permission wizard.

---

## Build

Requirements: Android Studio Ladybug+ (JDK 17), Android SDK 35.

```bash
# In Android Studio: Open the project root and press Run.
# Or with a local Gradle 8.9+ installation:
gradle :app:assembleDebug          # debug APK → app/build/outputs/apk/debug/
gradle :app:bundleRelease          # release AAB → app/build/outputs/bundle/release/
gradle :app:testDebugUnitTest      # JVM unit tests
```

The Gradle wrapper properties target Gradle 8.9; the wrapper JAR is intentionally not committed
(it is a binary). Android Studio generates it on first open, or run `gradle wrapper` once.

Release signing: create `keystore.properties` in the repository root:

```properties
storeFile=release.keystore
storePassword=…
keyAlias=…
keyPassword=…
```

Without it, `bundleRelease` still produces an unsigned AAB (useful for CI validation).

### CI

`.github/workflows/android.yml` runs on every push and pull request:

1. `tools/check_resources.py` — SDK-free static checks (string/drawable references, AR/EN key
   parity, placeholder parity). Fails fast before Gradle starts.
2. `:app:testDebugUnitTest` — the pure-JVM suite.
3. `:app:assembleDebug` — installable debug APK.
4. `:app:bundleRelease` — release AAB (unsigned unless `keystore.properties` exists).
5. `:app:lintDebug` — advisory only, uploaded as a report; it never blocks the artifacts.

Artifacts: **`faresblur-debug-apk`** (install with `adb install -r app-debug.apk`),
**`faresblur-release-aab`**, `unit-test-report`, `lint-report`.

### Tools

| Script | Purpose |
|---|---|
| `tools/check_resources.py` | Static resource/translation integrity check (also run by CI) |
| `tools/fetch_blocklist.sh` | Downloads and validates a hosts-style adult-domain blocklist into `assets/blocklist/seed_blocklist.txt` (≥5000 entries) |
| `tools/verify_model_assets.sh` | Validates a drop-in `.tflite` + `labels.txt` against `docs/MODEL.md` (exit 2 = no model bundled, baseline engine in use) |
| `tools/export_model.py` | Commented reference for exporting/quantising a model; downloads nothing |

All four are offline-safe: nothing is fetched during a build.

---

## Permissions and why

| Permission | Why | If denied |
|---|---|---|
| Accessibility service | Overlay over other apps, foreground-app awareness, browser search-field inspection | No cover can be drawn; no search guard |
| MediaProjection (consent per session) | Frame analysis | No pixel detection at all |
| VpnService (consent) | Local DNS filter | No domain blocking |
| POST_NOTIFICATIONS | Mandatory foreground-service notification + event/failure alerts | Status hidden, service notification suppressed by the system |
| Battery optimisation exemption (optional) | Reduce the chance of monitoring being killed while idle | Monitoring may stop after long idle |

`SYSTEM_ALERT_WINDOW` is **not** requested — overlays go through the accessibility service.
`QUERY_ALL_PACKAGES` is **not** requested — only the packages in the compatibility registry are
declared in `<queries>`.

---

## Project layout

```
app/src/main/java/com/faresblur/
├── ai/                     FARES VISION AI: engines, heuristic core, policy, self-test
│   ├── heuristic/          SkinAnalyzer (pure), HeuristicScorer, HeuristicSkinEngine
│   ├── tflite/             TfliteVisionEngine (optional bundled model)
│   ├── policy/             ProtectionPolicy (thresholds, engine-aware scaling)
│   └── text/               SearchQueryClassifier (ar + en)
├── blur/                   Overlay bridge/controller, window manager, shield view, state machine
├── core/                   Model types, config, secure storage, registry, runtime state, DI
├── database/               Room entities, DAOs, EventRepository
├── features/               Compose UI (theme, components, screens) + AppViewModel
├── monitoring/             DeviceConditions, DiagnosticsRunner
├── network/                BlocklistUpdateWorker (validated HTTPS updates)
├── permissions/            PermissionManager (real system-state checks)
├── security/               DomainMatcher/DomainBlocklist, BlocklistRepository, KeystoreCrypto
└── services/               accessibility/, screen_capture/, vpn/, protection_manager/
```

Layer rules: UI never touches Android services directly (only `AppViewModel`), services never
touch Compose, and all inference/settings logic is pure enough to be unit-tested.

More detail: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## Testing

```bash
gradle :app:testDebugUnitTest        # 56 JVM tests
python3 tools/check_resources.py     # resource + translation integrity (no SDK needed)
```

56 JVM tests cover the deterministic core: domain normalisation/matching, hosts-file parsing,
DNS wire format (including CNAME SafeSearch and blocked responses), IPv4/UDP round-trips, search
classifier (Arabic normalisation, obfuscation, safe-context damping), adaptive sampling maths,
threshold policy, shield state machine, and the heuristic analyser/scorer. Per-suite counts live
in [docs/TESTING.md](docs/TESTING.md).

Device-level test plan (manual, because it needs real apps): [docs/TESTING.md](docs/TESTING.md).

There is deliberately **no** test asserting detection accuracy: that requires a labelled,
licensed dataset, and claiming it without one would be dishonest.

---

## Privacy in one paragraph

All inference is on-device. Frames live in memory for the duration of one classification and are
recycled immediately. No screenshots, frames, thumbnails or query text are written to disk or
sent anywhere. History stores only: timestamp, layer, category, confidence band, package name and
(for web blocks) the blocked domain. Settings are stored locally; the custom domain list is
AES-256-GCM encrypted with an Android Keystore key. The only network request the app makes is an
optional HTTPS blocklist download. Details: [docs/PRIVACY_POLICY.md](docs/PRIVACY_POLICY.md).

---

## Known limitations (short version)

See [docs/LIMITATIONS.md](docs/LIMITATIONS.md) for the full list with technical reasons.

1. No optical blur of other apps' pixels — occlusion only.
2. `FLAG_SECURE` apps (banking, DRM video, some chat screens) are uncapturable; the app detects
   this and reports it instead of pretending to protect.
3. Screen capture requires a fresh system consent dialog after every stop/reboot.
4. DNS filtering does not stop content served from allowed domains, in-app browsers, or
   encrypted DNS (Private DNS/DoH) beyond the blocked resolver endpoints; IPv6 DNS is not
   intercepted.
5. SafeSearch covers Google, Bing and YouTube only.
6. Search-query inspection depends on the browser exposing editable text to accessibility.
7. Sampling means the first frames of a new scene can be visible before protection engages.

---

## Licence / status

Project code: provided as-is for the repository owner. The optional vision model and any
third-party blocklist have their own licences — see `docs/MODEL.md` and `docs/COMPATIBILITY.md`
before shipping.
