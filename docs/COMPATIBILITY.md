# Compatibility matrix (source of truth: `ProtectedAppRegistry.kt`)

Support levels are **assessed per app**, never assumed. `FULL` is only ever shown after a
successful on-device capture probe; the registry itself never claims it.

Legend: `SF` screen frames · `VF` video frames · `FC` full-screen cover · `RC` region cover ·
`SQ` search-field inspection · `DB` domain block

| App | Group | Base level | Capabilities | Documented limitations |
|---|---|---|---|---|
| Facebook | Social | Partial | SF, VF, FC, RC, DB | no DOM access, in-app browser, probe required |
| Instagram | Social | Partial | SF, VF, FC, RC, DB | no DOM access, in-app browser, probe required |
| TikTok | Social | Partial | SF, VF, FC, RC | no DOM access, in-app browser, probe required |
| Snapchat | Social | Partial | SF, VF, FC | `FLAG_SECURE` possible, no DOM access, probe required |
| X | Social | Partial | SF, VF, FC, RC, DB | no DOM access, in-app browser, probe required |
| Reddit | Social | Partial | SF, VF, FC, RC, DB | no DOM access, in-app browser, probe required |
| Pinterest | Social | Partial | SF, VF, FC, RC, DB | no DOM access, probe required |
| Threads | Social | Partial | SF, VF, FC, RC | no DOM access, in-app browser, probe required |
| Telegram | Messaging | Partial | SF, VF, FC, RC | `FLAG_SECURE` possible (secret chats), pixels only, probe required |
| WhatsApp | Messaging | Partial | SF, VF, FC | `FLAG_SECURE` possible (view-once), pixels only, probe required |
| Messenger | Messaging | Partial | SF, VF, FC | no DOM access, pixels only, probe required |
| Discord | Messaging | Partial | SF, VF, FC, DB | no DOM access, pixels only, probe required |
| YouTube / Shorts | Video | Partial | SF, VF, FC, RC, DB | DRM video black in capture, no DOM access, probe required |
| Chrome | Browser | Partial | SF, VF, FC, RC, SQ, DB | no DOM access, probe required |
| Firefox | Browser | Partial | SF, VF, FC, RC, SQ, DB | no DOM access, probe required |
| Edge | Browser | Partial | SF, VF, FC, RC, SQ, DB | no DOM access, probe required |
| Opera / Mini | Browser | Partial | SF, VF, FC, RC, SQ, DB | no DOM access, probe required |
| Brave | Browser | Partial | SF, VF, FC, RC, SQ, DB | no DOM access, probe required |
| Samsung Internet | Browser | Partial | SF, VF, FC, RC, SQ, DB | no DOM access, probe required |
| Vivaldi | Browser | Partial | SF, VF, FC, RC, SQ, DB | no DOM access, probe required |

## Why nothing is `FULL` in the registry

"Full" would mean: every screen capturable, every scene analysed, every URL visible. Android
does not permit that for any third-party app. The registry's `PARTIAL` baseline plus the probe
verdict (`CAPTURABLE` / `BLOCKED`) is the honest maximum:

* `CAPTURABLE` → support stays Partial but is now *verified on this device* (UI shows the probe
  result),
* `BLOCKED` → support drops to `NONE` with the reason,
* `UNKNOWN` → base level is shown and the UI asks you to run a probe.

## Business risk notes

* Adding an app to this registry does **not** create an agreement with that platform. Names are
  used descriptively; no logos or brand assets are bundled (the UI renders an initial letter).
* Do not ship a store description that implies partnership or endorsement.
* If you bundle a third-party domain blocklist, respect its licence and attribution (the default
  feed is fetched at runtime, not vendored).
