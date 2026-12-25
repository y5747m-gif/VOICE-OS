# FARES BLUR — Privacy Policy (template)

_Last updated: 2026-12-25. This is the policy shipped with the app's release; adapt the contact
details before publishing._

## Summary

FARES BLUR analyses screen content **on your device only**. It does not upload images, does not
record what you see, and does not sell or share data. There is no analytics SDK, no advertising
SDK and no account.

## What is processed, where, and for how long

| Data | Where | Retention |
|---|---|---|
| Screen frames (capture) | Device memory | Discarded immediately after the classification call returns |
| Classification result | Device memory | Used to decide cover/block; only the summary is stored (see below) |
| Search query text (supported browsers) | Device memory | Discarded after local classification; **never** stored or logged |
| Protection events | Local Room database | Timestamp, layer, category, confidence %, app package, blocked domain. Default 30 days, user-configurable 1–180, deletable any time |
| Custom blocked domains | Local storage, AES-256-GCM encrypted with a non-exportable Android Keystore key | Until deleted |
| Settings | Local Preferences DataStore | Until deleted |
| App capture probe results | Local Room database | Until deleted |

## What is never collected

* No screenshots, frames, thumbnails or recordings are written to disk.
* No passwords, keystrokes, messages, contact lists or clipboard content. Password fields are
  explicitly skipped and keyboards are never observed.
* No account, email, phone number or device identifier.
* No location, contacts, call logs, SMS, or storage access.
* No browsing history is uploaded; only blocked domains are counted locally.

## Network use

The app performs exactly one kind of outbound request: an **optional HTTPS download of a
blocklist** (WorkManager, unmetered network by default). The response is validated and stored
locally; only the list itself is fetched. No identifiers are attached beyond a plain
`User-Agent`. If you never trigger an update and the periodic job is disabled, the app makes no
network requests other than the DNS relay described below.

DNS relay: when the local DNS filter is active, non-blocked DNS queries are forwarded to the
configured public resolver (Cloudflare `1.1.1.1` / `1.0.0.1`) over a socket excluded from the
tunnel. The app itself does not log those queries. Your resolver may log them, as any resolver
would.

## Permissions

* **Accessibility** — to draw the protection overlay over other apps, to know which app is in the
  foreground, and to inspect editable search fields in supported browsers.
* **MediaProjection** — to analyse visible frames. Always requires your explicit consent, per
  session, and can be revoked at any time.
* **VpnService** — to answer DNS queries locally for blocked domains. The tunnel is local; no
  traffic is proxied to any server.
* **Notifications** — the mandatory foreground-service notification and protection alerts.
* **Battery optimisation exemption** (optional) — reduces the chance of monitoring being killed
  while the device is idle.

## Children

The app is a protective tool intended for parents/guardians and adult users. It does not collect
personal data from children because it does not collect personal data at all. Guardianship is
still required: no filter is a substitute for supervision.

## Your controls

* Privacy Center → **Delete all local data** removes history, probe results, custom domains and
  settings, and stops protection.
* History → **Clear history** removes all events.
* Revoking any permission stops the corresponding protection layer immediately; the app reports
  the layer as stopped rather than pretending otherwise.

## Security

* Configuration secrets are encrypted with AES-256-GCM; the key is generated in and never leaves
  the Android Keystore.
* Android backup and device transfer are disabled for app data (`allowBackup=false`, data
  extraction rules exclude everything), so encrypted blobs cannot leak off-device via backup.
* No third-party crash reporter is included. Crash logs, if enabled by the OEM, remain on-device.

## Changes & contact

Material changes will be noted in the release notes and in-app. Contact: _add your support
address before publishing_.
