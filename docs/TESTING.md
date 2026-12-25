# Testing

## Automated (runs anywhere)

```bash
gradle :app:testDebugUnitTest
```

Covered — **56 tests**, pure JVM, no Android framework and no emulator:

| Suite | Tests | What it proves |
|---|---|---|
| `DomainMatcherTest` | 7 | URL → domain normalisation (scheme/port/trailing dot/`www.`), validity rules, suffix matching, sub-domain blocking, hosts-file parsing (adblock + hosts syntax) |
| `SearchQueryClassifierTest` | 7 | safe queries stay safe, explicit ones flag (EN + AR), obfuscation (`p0rn`, `porn!!!`, repeated letters), safe-context damping, determinism |
| `DnsPacketTest` | 8 | query parsing, blocked `0.0.0.0` answers, NXDOMAIN rcode, CNAME SafeSearch encoding + answer count, name encoding, IPv4 conversion, UDP round-trip |
| `DnsFilterTest` | 6 | blocklist / custom-domain / DoH-endpoint attribution, SafeSearch redirect on/off, allowance, sub-domain coverage |
| `AdaptiveSamplerTest` | 9 | base interval, thermal scaling, battery/power-save scaling, unsafe-scene halving, clamping, `shouldAnalyse`, scene delta, black-frame detection |
| `ProtectionPolicyTest` | 6 | threshold gating, heuristic engine scaling, explicit→BLOCK, region→COVER_REGION, uncertain behaviour modes, threshold clamping |
| `ShieldStateMachineTest` | 5 | immediate cover, hold window (anti-flicker), temporary mode, reveal suppression, idle |
| `SkinAnalyzerTest` | 8 | skin coverage maths, largest component, dark-frame neutrality, confidence cap ≤ 0.62, no `SEXUAL_CONTENT` from the baseline, determinism |

Not covered automatically, on purpose: accuracy of detection (needs a licensed labelled set) and
anything requiring a real device (see below).

## Manual device plan

Use **synthetic** test material only (generated patterns, public-domain non-explicit images).
Never test with real adult content.

### A. Baseline / pipeline
1. Fresh install → onboarding → permission wizard. Deny everything: the dashboard must show
   INACTIVE and each layer STOPPED/PERMISSION_MISSING.
2. Grant accessibility only → overlays available, capture still blocked → dashboard shows
   PARTIAL with an explicit reason.
3. Grant MediaProjection → capture starts, notification appears, frames counter increases.

### B. Per-app capture probes (compatibility registry)
For each installed app in the registry: open it, run "Run capture probe", scroll a feed for ~5 s.
Expected:
* probe verdict `CAPTURABLE` → support rises to verified level;
* probe verdict `BLOCKED` → support shows `NONE` + "capture blocked" message.

### C. Social feeds / video
* Facebook / Instagram / TikTok / X / Reddit feeds and reels: scroll synthetic-content test
  accounts; check that a cover appears for synthetic unsafe frames and disappears after safe
  frames (~1.7 s hold).
* YouTube: normal videos are capturable; DRM/purchased content shows black frames → the app
  must report `frames_protected`, not fake a detection.

### D. Browsers
* Chrome and Firefox: type an unsafe query into the search box → local classification warning.
* Visit a domain from the blocklist → DNS block; if the browser exposes the URL, the blocking
  notice appears.
* Enable Private DNS → the app must warn that filtering is bypassed.

### E. Failure paths (all must be visible, none silent)
| Scenario | Expected |
|---|---|
| Revoke screen capture from the system UI | Service stops, notification, dashboard shows STOPPED with `projection_revoked` |
| Turn off the VPN in system settings | `onRevoke`, layer STOPPED, failure notification if enabled |
| Disable the accessibility service | Shield cannot draw → `accessibility_disabled` reported |
| Force-stop the app | Everything stops; next open shows remaining-consent requirements |
| Reboot | DNS filter restored (if enabled), capture reported as requiring consent again |
| Battery saver on | Sampling interval stretches (log + dashboard throttle reason) |
| Device hot (sustained load) | Thermal status ≥ MODERATE stretches the interval |
| Turn the screen off | Monitoring pauses, no inference |

### F. Resource checks
* Leave protection on for 30 min on a feed: no `WindowManager.BadTokenException` in logcat, no
  growing window count (`adb shell dumpsys window | grep faresblur`), memory flat.
* Rotate the device while a shield is visible: the overlay must re-layout, not duplicate.
* Toggle protection 20× quickly: no orphaned overlays, no leaked `ImageReader`.

### G. Privacy verification
```bash
adb shell run-as com.faresblur ls -R files cache
adb shell run-as com.faresblur sqlite3 databases/faresblur.db "select * from protection_events limit 5;"
```
Expected: no image files anywhere; event rows contain only timestamp/module/category/confidence/
package/domain. No query text.

## Static checks (no SDK needed)

```bash
python3 tools/check_resources.py   # 250 stringResource/getString call sites, AR/EN parity, drawables
tools/verify_model_assets.sh       # only if a .tflite model was dropped in
```

`check_resources.py` also verifies that every `stringResource(...)`/`getString(...)` call passes
exactly as many format arguments as the string declares — Kotlin's varargs accept any count, so a
mistake there is a silent runtime crash or a literal `%1$s` in the UI.

## CI

`.github/workflows/android.yml` runs, in order: the static resource checks, `testDebugUnitTest`,
`assembleDebug`, `bundleRelease`, then advisory `lintDebug`. It uploads the debug APK, the release
AAB, the test report and the lint report as artifacts.
