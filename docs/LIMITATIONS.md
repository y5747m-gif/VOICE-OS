# Limitations — full disclosure

FARES BLUR is a filter, not a guarantee. This file exists so nobody — user, reviewer or
developer — can be misled by the UI.

## Bundled blocklist size

`app/src/main/assets/blocklist/seed_blocklist.txt` contains **39 curated domains**, not a
full adult-domain list (hundreds of thousands of entries would bloat the APK and go stale
before release). A fresh install therefore blocks the most-visited sites only; run
`tools/fetch_blocklist.sh` at build time or `Settings → Web → Update blocklist` at runtime to
get the full, validated list. The UI always displays the real entry count, never a claimed one.

## 1. Screen capture

| Limit | Technical reason | What the app does |
|---|---|---|
| Consent required per session | `MediaProjection` tokens are single-use; API 34 enforces it | Shows "permission missing / consent required"; never claims protection is active |
| `FLAG_SECURE` windows return black frames | The compositor replaces content for any non-system capture | Detects near-uniform black frames, marks the app `BLOCKED` after a probe, reports `frames_protected` |
| Some surfaces are not composited into the capture (secure video planes, hardware overlays) | DRM/secure paths bypass the virtual display | Documented per app (`DRM_PROTECTED_VIDEO`) |
| Capture stops when the service dies | MediaProjection is bound to the process/service | `onStop` → stop + notification; no silent recovery |
| Screen off | No frames are produced | Monitoring pauses (and reports it) |

## 2. Overlay / blur

* A third-party app **cannot** apply a blur filter to another app's pixels. "Blur" here is an
  occluding frosted shield. Intensity changes opacity/feather.
* Overlays appear **after** detection; the first frames of a scene can therefore be visible.
* If the accessibility service is disabled, its window channel disappears — the app then reports
  `accessibility_disabled` instead of pretending content is covered.
* Region cover depends on the detector localising a region. The heuristic baseline can only
  report the largest connected skin-like component; a trained model may return no region at all,
  in which case the cover is full-screen.

## 3. Detection quality

* The bundled baseline is a **hand-written heuristic**, not a trained classifier. It is
  tone- and lighting-dependent, can fire on sand/wood/beige walls, and can miss dark or
  differently-lit content. Its confidence is capped at 0.62 for that reason.
* No accuracy figure is published because no labelled evaluation set was used. FAQ-style numbers
  ("99% accuracy") would be fabricated.
* `SEXUAL_CONTENT` is never produced by the baseline engine.
* Frame sampling means fast scene changes can be missed entirely.

## 4. DNS filtering

| Limit | Reason |
|---|---|
| Only DNS is intercepted | The tunnel routes two `/32` resolver addresses; no traffic is proxied (by design — proxying would mean inspecting content) |
| Private DNS / DoH bypasses it | Encrypted resolvers are not readable; the app blocks the well-known DoH endpoints and warns when Private DNS is on |
| IPv6 resolvers are not intercepted | Only IPv4 tun routes are configured |
| No blocking *page* from DNS | A DNS answer cannot render HTML; blocked names simply fail. The blocking notice appears when a browser exposes the blocked URL text |
| CDN/edge-hosted adult content on allowed domains | Domain-level filtering cannot see paths |
| Apps using their own resolvers/hosts | Out of reach |

## 5. Search protection

* Only editable, non-password fields inside the registered browser packages are inspected
  (password input types are explicitly skipped).
* Depends on the browser exposing the field through accessibility; not guaranteed.
* The query is classified and immediately discarded — it is not stored, logged or uploaded.
* Classification is lexicon + context heuristics, not an ML model; unusual phrasing or heavy
  obfuscation can evade it.

## 6. Platform / policy

* Accessibility and VPN usage are Play-policy-sensitive; see `PLAY_POLICY.md`. Declarations and
  justifications must be kept truthful when publishing.
* Background execution limits mean monitoring can be killed; the app then shows STOPPED.
* Boot restore can only re-establish the DNS filter; screen capture always needs the user again.

## 7. Not implemented (deliberately)

* Reading other apps' UI trees, captions, DOM or messages.
* Screenshot storage, upload or remote analysis.
* Bypassing `FLAG_SECURE`, DRM, or any OS security boundary.
* Blocking by keyword inside encrypted messaging content.
