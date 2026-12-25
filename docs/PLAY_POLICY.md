# Google Play policy notes (read before publishing)

FARES BLUR uses two capabilities that Play reviews closely. Both are allowed, but only with
accurate declarations.

## 1. AccessibilityService

Play's AccessibilityService policy allows accessibility use for **users with disabilities** or
for apps whose core functionality genuinely requires it, provided the declaration is accurate.
Content filtering/child-safety apps have historically been approved when the declaration states
exactly what is accessed and why.

What this app does with accessibility:

* reads the **package name** of the foreground window,
* reads **editable, non-password** text fields inside listed browsers (search boxes),
* reads window **title/text events** in browsers to spot a blocked URL,
* draws an overlay window above other apps.

What it must **not** do (and does not) in this codebase: read other apps' full view trees,
collect messages, capture keystrokes, or read password fields. The service configuration in
`res/xml/accessibility_service_config.xml` requests only the event types needed and does **not**
set `flagRetrieveInteractiveWindows`.

Play Console → App content → Accessibility API: describe the above, link this document and the
privacy policy, and include the in-app permission explanation (screenshot the wizard).

## 2. VpnService

Play requires VPN apps to:

* use the VPN API only for the declared purpose,
* not redirect or manipulate traffic unrelated to the VPN's function,
* declare data collection accurately,
* disclose the use of `VpnService` in the store listing (Data safety + "VPN" declaration).

This implementation:

* routes **only** the DNS resolver addresses (`/32` routes) — it does not proxy or inspect other
  traffic,
* does not collect, redirect or sell any traffic data,
* answers blocked names locally and forwards other DNS queries to a public resolver,
* uses the `specialUse` foreground-service type with a subtype property explaining the purpose:
  `Local DNS content filter: answers blocked domains and forwards all other DNS queries. Never
  proxies or inspects traffic.`

If you later add full-tunnel proxying, the declaration, the privacy policy and this document must
be updated before release — the current text would become false.

## 3. MediaProjection

* Consent is obtained through `MediaProjectionManager.createScreenCaptureIntent()` every session.
* The foreground service declares `foregroundServiceType="mediaProjection"` and posts the
  required notification.
* No capture data is stored or transmitted. Google requires an explicit disclosure for screen
  capture in the Data safety form: "Screen content is processed ephemerally, on-device, and is
  not collected."

## 4. Data safety form (suggested answers)

| Question | Answer |
|---|---|
| Does your app collect or share any required user data types? | No (processing is ephemeral and on-device; aggregated counters stay local) |
| Is data encrypted in transit? | Not applicable — no user data is transmitted |
| Can users request deletion? | Yes — in-app "Delete all local data" |
| Does the app use advertising/analytics SDKs? | No |

## 5. Restricted permissions

* `QUERY_ALL_PACKAGES` — **not** used. Package visibility is declared for the specific apps in
  the compatibility registry only.
* `SYSTEM_ALERT_WINDOW` — **not** used.
* `MANAGE_EXTERNAL_STORAGE`, `READ_SMS`, `READ_CONTACTS`, `ACCESS_FINE_LOCATION` — not requested.

## 6. Age rating & content

The app filters adult content but does not display it. Declare "utility/parental control" and
avoid any store imagery that could be read as adult content.

## 7. Claims

Do not use store copy claiming universal support or guaranteed detection; the capability matrix
in `README.md` and `LIMITATIONS.md` is the source of truth and must stay consistent with what the
app shows in the compatibility registry.
