#!/usr/bin/env python3
"""Rewrite the two strings files for the blur-only app: keep what the code uses, add the new keys."""
import re
import xml.etree.ElementTree as ET
from pathlib import Path
from xml.sax.saxutils import escape

APP = Path(__file__).resolve().parents[1] / "app" / "src" / "main"

used = set()
for kotlin in (APP / "java").rglob("*.kt"):
    used.update(re.findall(r"\bR\.string\.(\w+)", kotlin.read_text(encoding="utf-8")))
used.update(re.findall(r"@string/(\w+)", (APP / "AndroidManifest.xml").read_text(encoding="utf-8")))
for xml in (APP / "res" / "xml").glob("*.xml"):
    used.update(re.findall(r"@string/(\w+)", xml.read_text(encoding="utf-8")))
for xml in (APP / "res" / "values").glob("*.xml"):
    if xml.name != "strings.xml":
        used.update(re.findall(r"@string/(\w+)", xml.read_text(encoding="utf-8")))

OVERRIDE = {
    "en": {
        "settings_intro": "Change the language, the look and the font of the app.",
        "about_privacy": "Every decision the app makes happens on this phone: no account, no analytics, no upload. The domain list, the screen monitor and the blur all run locally.",
        "shield_intro": "Blocks porn sites, adult apps and sexual content on this phone, and blurs the screen when something gets through. Everything runs locally, with no account and nothing uploaded.",
        "shield_perm_overlay_detail": "Lets the blur cover an offending app and hide whatever opened.",
        "shield_perm_notifications_detail": "So the blur guard status notification is clearly visible while it runs.",
        "shield_perm_screen": "Screen sharing for the blur guard",
        "shield_perm_screen_detail": "Optional. Android asks again every time it starts and shows its cast indicator. Only a tiny blurred tile is kept, in memory, and nothing is saved.",
        "shield_layer_monitor_detail": "Follows the foreground app, address bars and on-screen words, then blurs the screen and closes blocked content immediately.",
        "shield_pin_detail": "With a PIN set, turning protection off asks for it first. The phone owner can still uninstall the app or revoke its Android permissions, so this is a self-control aid, not a tamper-proof lock.",
        "shield_limits": "Apps using their own DNS-over-HTTPS can pass the domain filter, and the screen monitor only covers part of that. The image check is a rough estimate, not a nudity classifier, and the blur is a layer above the screen rather than a change inside the other app.",
        "shield_blocked_title": "Screen blurred",
        "shield_blocked_detail": "Fares Blur blurred this screen. Nothing was recorded, screenshotted or uploaded.",
    },
    "ar": {
        "settings_intro": "غيّر اللغة والشكل والخط بتاع التطبيق.",
        "about_privacy": "كل قرارات التطبيق بتحصل على الموبايل: مفيش حساب، مفيش تحليلات، مفيش رفع لأي حاجة. قايمة النطاقات والمراقبة والبلور كلهم محليين.",
        "shield_intro": "بيحجب مواقع إباحية وتطبيقات ومحتوى جنسي على الموبايل، وبيبلّر الشاشة لما حاجة تعدّي. كل حاجة محلية — من غير حساب ومن غير رفع.",
        "shield_perm_overlay_detail": "بيخلي غطاء البلور يغطي التطبيق المخالف ويخفي اللي اتفتح.",
        "shield_perm_notifications_detail": "عشان إشعار البلور يبان بوضوح طول ما هو شغال.",
        "shield_perm_screen": "تصوير الشاشة لحراسة البلور",
        "shield_perm_screen_detail": "اختياري. أندرويد بيطلب الموافقة كل مرة وبيظهر مؤشر التسجيل. بيتحفظ في الذاكرة صورة صغيرة مبلّرة بس — مفيش أي حفظ.",
        "shield_layer_monitor_detail": "بيتابع التطبيق اللي قدامك وشرائط العناوين والكلمات على الشاشة، وبيبلّر الشاشة ويقفل المحتوى المحجوب فورًا.",
        "shield_pin_detail": "لما تحط رمز PIN، إيقاف الحماية بيطلبه الأول. صاحب الموبايل لسه يقدر يمسح التطبيق أو يلغي أذوناته، فالرمز مساعد لضبط النفس مش قفل مستحيل كسره.",
        "shield_limits": "تطبيقات بتستخدم DNS-over-HTTPS خاص بيها ممكن تعدّي فلتر النطاقات، والمراقبة بتغطي جزء منها. فحص الصور تقدير خشن مش كاشف عُري، والبلور طبقة فوق الشاشة مش تعديل جوه التطبيق التاني.",
        "shield_blocked_title": "الشاشة اتبلّرت",
        "shield_blocked_detail": "فارس بلور بلّر الشاشة دي. مفيش أي حاجة اتسجلت ولا اتصورت ولا اترفعت.",
    },
}

NEW = [
    # key, english, arabic
    ("nav_blur", "Blur", "البلور"),
    ("blur_kicker", "BLUR ON SCREEN", "البلور على الشاشة"),
    ("blur_title", "Screen blur", "بلور الشاشة"),
    ("blur_intro", "When something blocked appears, Fares Blur freezes the screen, shrinks it to a tiny tile and stretches that back over the display, so the content stays unreadable instead of vanishing behind a black box.",
     "لما يظهر حاجة محجوبة، فارس بلور بيجمّد الشاشة، يصغّرها لصورة صغيرة خالص، ويفردها تاني على الشاشة كلها — المحتوى يفضل مش مقروء بدل ما يختفي ورا صندوق أسود."),
    ("blur_status_on", "Blur guard is running", "البلور شغال"),
    ("blur_status_off", "Blur guard is not running", "البلور مش شغال"),
    ("blur_layer_toggle", "Blur blocked screens", "بلور الشاشات المحجوبة"),
    ("blur_layer_detail", "Fires on every block: a domain, an app, an on-screen word or the image check. Needs the screen-sharing consent.",
     "بيشتغل مع أي حجب: نطاق، تطبيق، كلمة على الشاشة، أو فحص صورة. محتاج موافقة تصوير الشاشة."),
    ("blur_capture_start", "Start the blur guard", "شغّل البلور"),
    ("blur_capture_again", "Ask Android for screen access again", "اطلب إذن تصوير الشاشة تاني"),
    ("blur_capture_note", "Android asks for screen sharing every time the guard starts, and shows its cast indicator while it runs.",
     "أندرويد بيطلب موافقة تصوير الشاشة كل مرة البلور يبدأ، وبيظهر مؤشر التسجيل طول ما هو شغال."),
    ("blur_needs_monitor", "Screen monitoring is off, so nothing triggers the blur. Turn the monitor on in the Shield tab.",
     "مراقبة الشاشة مقفولة، فمفيش حاجة تشغّل البلور. شغّل المراقبة من تبويب الحماية."),
    ("blur_strength_title", "Blur strength", "قوة البلور"),
    ("blur_strength_detail", "How small the tile gets before it is stretched over the screen. Stronger means less recognisable, and a little more work for the phone.",
     "قد إيه الصورة تتصرّغ قبل ما تتمدد على الشاشة. أقوى يعني أقل وضوح وتعب بسيط زيادة للموبايل."),
    ("blur_level_light", "Light", "خفيف"),
    ("blur_level_light_detail", "Soft blur. Shapes stay visible.", "بلور بسيط، الشكل لسه باين."),
    ("blur_level_medium", "Medium", "متوسط"),
    ("blur_level_medium_detail", "The default: the screen is plainly unreadable.", "الافتراضي: الشاشة مش مقروءة خالص."),
    ("blur_level_strong", "Strong", "قوي"),
    ("blur_level_strong_detail", "Almost flat colour, the most private option.", "لون شبه مسطح، أكتر خيار محافظ على الخصوصية."),
    ("blur_preview_action", "Show a blur preview", "شوف شكل البلور"),
    ("blur_preview_detail", "Runs the real cover for six seconds over this app. It needs the Display over other apps permission, and a running guard for a true frozen-screen blur.",
     "بيشغّل نفس الغطاء الحقيقي ٦ ثواني فوق التطبيق. محتاج إذن «العرض فوق التطبيقات»، ومحتاج البلور شغال عشان يبان على شاشة حقيقية."),
    ("blur_preview_needs_overlay", "Allow Display over other apps in the Shield tab first, then try the preview again.",
     "فعّل إذن «العرض فوق التطبيقات» من تبويب الحماية الأول، وبعدها جرّب المعاينة."),
    ("blur_scan_title", "On-screen image check", "فحص الصور على الشاشة"),
    ("blur_scan_detail", "Optional and experimental: the same tiny tile feeds a skin-tone estimate that runs on the phone.",
     "اختياري وتجريبي: نفس الصورة الصغيرة بتتفحص لتقدير ألوان البشرة على الموبايل."),
    ("blur_scan_toggle", "Check screen images", "افحص صور الشاشة"),
    ("blur_scan_toggle_detail", "Samples the screen a few times a minute and blurs when skin-like colours dominate a frame. Faces and portraits can trigger it; it is not a nudity classifier.",
     "بياخد عينات من الشاشة كذا مرة في الدقيقة ويبلّر لما ألوان البشرة تغلب الصورة. الوشوش والصور الشخصية ممكن تفعّله، وهو مش كاشف عُري."),
    ("blur_limits_title", "Honest limits", "حدود واضحة"),
    ("blur_limits", "The blur is drawn over the screen, not inside the other app: apps that draw above overlays, such as some video players, may show through for a moment. The tile is a few kilobytes, lives in memory only and dies with the guard.",
     "البلور بيتحط فوق الشاشة، مش جوّه التطبيق التاني: تطبيقات بترسم فوق الطبقات (زي بعض مشغلات الفيديو) ممكن تبان لحظة. الصورة الصغيرة كام كيلوبايت، في الذاكرة بس، وبتروح مع الخدمة."),
    ("blur_overlay_badge", "FARES BLUR", "فارس بلور"),
    ("blur_open_app", "Open Fares Blur", "افتح فارس بلور"),
    ("blur_notification", "Blur guard is running: the screen is blurred when something blocked appears",
     "البلور شغال: الشاشة بتتبلّر لما يظهر حاجة محجوبة"),
    ("shield_layer_blur", "Blur blocked screens", "بلور الشاشات المحجوبة"),
    ("shield_layer_blur_detail", "Covers a blocked screen with a frozen, heavily blurred copy of it instead of a black box. Asks for screen-sharing consent.",
     "بيغطي الشاشة المحجوبة بنسخة مجمّدة ومبلّرة منها بدل الصندوق الأسود، وبيطلب موافقة تصوير الشاشة."),
    ("settings_language_arabic", "العربية", "العربية"),
    ("settings_language_english", "English", "English"),
    ("settings_appearance_dark", "Always dark", "داكن دايمًا"),
    ("settings_appearance_light", "Always light", "فاتح دايمًا"),
    ("settings_appearance_system", "Follow the phone", "حسب الموبايل"),
    ("settings_font_modern", "Modern", "عصري"),
    ("settings_font_bold", "Bold", "عريض"),
    ("settings_font_light", "Light", "رفيع"),
    ("settings_font_condensed", "Condensed", "مضغوط"),
    ("settings_font_serif", "Serif", "سيريف"),
    ("settings_font_mono", "Mono", "مونو"),
    ("settings_about_title", "About the app", "عن التطبيق"),
    ("settings_about_detail", "Version, what it does and what it does not.", "الإصدار، بيعمل إيه، ومش بيعمل إيه."),
    ("app_version", "Version %1$s", "الإصدار %1$s"),
    ("about_detail", "A local guard against porn on Android, built around a blur of the blocked screen.",
     "حماية محلية من الإباحية على أندرويد، أساسها بلور الشاشة المحجوبة."),
    ("about_what_title", "What it does", "بيعمل إيه"),
    ("about_what", "Three local layers: a domain filter over the system VPN, an accessibility monitor for apps, address bars and on-screen words, and a blur guard that covers a blocked screen with a frozen blurred copy of it. An optional image check looks at tiny colour grids for skin-like tones.",
     "تلات طبقات محلية: فلتر نطاقات عبر VPN النظام، مراقبة شاشة بإمكانية الوصول للتطبيقات وشرائط العناوين والكلمات على الشاشة، وحراسة بلور بتغطي الشاشة المحجوبة بنسخة مجمّدة مبلّرة منها. وفيه فحص صور اختياري بيبص على شبكة ألوان صغيرة ويقدّر ألوان البشرة."),
    ("about_privacy_title", "Privacy", "الخصوصية"),
    ("about_no_guarantee", "This is a self-control tool, not a parental-control product and not a tamper-proof lock. It needs your Android permissions to work, and the phone owner can always turn it off.",
     "ده أداة ضبط نفس، مش منتج رقابة أبوية ولا قفل مستحيل كسره. محتاج أذونات أندرويد عشان يشتغل، وصاحب الموبايل يقدر يقفله في أي وقت."),
]

HEADER = {
    "values": """<?xml version="1.0" encoding="utf-8"?>
<!-- English copy for the Fares Blur shield and blur screens. -->
<resources>
""",
    "values-ar": """<?xml version="1.0" encoding="utf-8"?>
<!-- Arabic (Egyptian) copy for the Fares Blur shield and blur screens. -->
<resources>
""",
}


def read_entries(folder, index):
    path = APP / "res" / folder / "strings.xml"
    entries = {}
    order = []
    for element in ET.parse(path).getroot().findall("string"):
        name = element.get("name")
        order.append(name)
        entries[name] = (element.text or "")
    return entries, order


def build(folder, index):
    entries, order = read_entries(folder, index)
    overrides = OVERRIDE["en" if folder == "values" else "ar"]
    out = []
    for name in order:
        if name not in used:
            continue
        text = overrides.get(name, entries[name])
        out.append((name, text))
    for name, english, arabic in NEW:
        out.append((name, english if folder == "values" else arabic))
    names = [name for name, _ in out]
    duplicates = {name for name in names if names.count(name) > 1}
    assert not duplicates, f"duplicate keys in {folder}: {sorted(duplicates)}"
    missing = used - set(names)
    assert not missing, f"unresolved keys in {folder}: {sorted(missing)}"
    body = "".join(f'    <string name="{name}">{escape(text, {chr(34): "&quot;"})}</string>\n' for name, text in out)
    path = APP / "res" / folder / "strings.xml"
    path.write_text(HEADER[folder] + body + "</resources>\n", encoding="utf-8")
    print(f"{folder}: {len(out)} strings")


build("values", 0)
build("values-ar", 1)
