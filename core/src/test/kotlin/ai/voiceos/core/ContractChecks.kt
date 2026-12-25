package ai.voiceos.core

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Dependency-light contract checks; these use an explicit test double, never production UI data. */
fun main() {
    verifyCommandContracts()
    verifyReleaseContracts()
    verifyShieldContracts()
}

internal fun verifyCommandContracts() = runBlocking {
    val grammar = LocalInterpreter()
    val calls = mutableListOf<DeviceAction>()
    val plans = mutableListOf<DeviceAction>()
    val engine = CommandEngine(grammar) { action ->
        calls += action
        when (action) {
            DeviceAction.WHATSAPP -> ActionResult.Failed(ActionFailure.NO_HANDLER)
            DeviceAction.BATTERY -> ActionResult.Battery(63)
            else -> ActionResult.Dispatched
        }
    }
    val supported = listOf(
        "لو سمحت، افتح الواتساب." to DeviceAction.WHATSAPP,
        "اِفتح واتس آب" to DeviceAction.WHATSAPP,
        "ممكن تفتحلي اليوتيوب؟" to DeviceAction.YOUTUBE,
        "  PLEASE, open   YouTube! " to DeviceAction.YOUTUBE,
        "افتح إنستغرام" to DeviceAction.INSTAGRAM,
        "open facebook" to DeviceAction.FACEBOOK,
        "شغّل سبوتيفاي" to DeviceAction.SPOTIFY,
        "افتح الكاميرا" to DeviceAction.CAMERA,
        "open the phone app" to DeviceAction.DIALER,
        "افتح خرائط جوجل" to DeviceAction.MAPS,
        "افتح الإعدادات" to DeviceAction.SETTINGS,
        "can you open Wi‑Fi settings, please?" to DeviceAction.WIFI,
        "افتح إعدادات البلوتوث" to DeviceAction.BLUETOOTH,
        "افتحلي إعدادات الموقع لو سمحت" to DeviceAction.LOCATION,
        "open display settings" to DeviceAction.DISPLAY,
        "what’s my battery level?" to DeviceAction.BATTERY,
        "البطّارية كام؟" to DeviceAction.BATTERY,
        "turn on protection" to DeviceAction.SHIELD_ON,
        "شغل الحماية" to DeviceAction.SHIELD_ON,
        "turn off protection" to DeviceAction.SHIELD_OFF,
        "اقفل الحماية" to DeviceAction.SHIELD_OFF,
    )
    supported.forEach { (text, action) ->
        check(grammar.interpret(text) == Interpretation.Matched(action)) { "Expected $action for $text" }
    }
    check(supported.map { it.second }.toSet() == DeviceAction.entries.toSet())

    val rejected = listOf(
        "" to Unmatched.EMPTY, "   ؟ " to Unmatched.EMPTY,
        "ا".repeat(241) to Unmatched.TOO_LONG,
        "افتح واتساب وابعت لمحمد إني هتأخر شوية" to Unmatched.UNSUPPORTED,
        "افتح واتساب وبعدين افتح اليوتيوب" to Unmatched.MULTIPLE,
        "فكرني بكرة الساعة 8 أكلم أحمد، وبعدها افتحلي يوتيوب وشغل فيديو تعليمي." to Unmatched.MULTIPLE,
        "open YouTube; send a message" to Unmatched.MULTIPLE,
        "open YouTube and then open the camera" to Unmatched.MULTIPLE,
        "open YouTube\nopen the camera" to Unmatched.UNSUPPORTED,
        "open YouTube and play a video" to Unmatched.UNSUPPORTED,
        "open YouTube, open camera please" to Unmatched.UNSUPPORTED,
        "open WhatsApp to message Mom" to Unmatched.UNSUPPORTED,
        "لا تفتح الكاميرا" to Unmatched.UNSUPPORTED,
        "شغل الواي فاي" to Unmatched.UNSUPPORTED,
        "turn off bluetooth" to Unmatched.UNSUPPORTED,
        "clear all history" to Unmatched.UNSUPPORTED,
        "call 12345" to Unmatched.UNSUPPORTED,
        "open com.example.arbitrary" to Unmatched.UNSUPPORTED,
        "open intent://send" to Unmatched.UNSUPPORTED,
        "open wallpaper" to Unmatched.UNSUPPORTED,
        "اتصل بمحمد" to Unmatched.UNSUPPORTED,
    )
    rejected.forEach { (text, reason) ->
        check(engine.submit(text, plans::add) == CommandResult.NotUnderstood(reason)) { "Unexpected parse for $text" }
    }
    check(calls.isEmpty() && plans.isEmpty()) { "Unmatched inputs cannot reach the executor" }

    check(engine.submit("open WhatsApp", plans::add) == CommandResult.Executed(
        DeviceAction.WHATSAPP, ActionResult.Failed(ActionFailure.NO_HANDLER),
    )) { "Failing adapter result must not become success" }
    check(engine.submit("البطارية كام؟", plans::add) == CommandResult.Executed(
        DeviceAction.BATTERY, ActionResult.Battery(63),
    ))
    check(engine.run(DeviceAction.CAMERA, plans::add) == CommandResult.Executed(
        DeviceAction.CAMERA, ActionResult.Dispatched,
    ))
    check(plans == calls && calls == listOf(DeviceAction.WHATSAPP, DeviceAction.BATTERY, DeviceAction.CAMERA))
    val cancelled = launch(start = CoroutineStart.LAZY) {
        engine.run(DeviceAction.MAPS) { cancel() }
    }
    cancelled.join()
    check(cancelled.isCancelled && calls.size == 3) { "Cancelled plans cannot dispatch" }
    check(DeviceAction.entries.map { it.key }.distinct().size == DeviceAction.entries.size)
    check(DeviceAction.entries.all { DeviceAction.fromKey(it.key) == it })
    check(DeviceAction.fromKey("anything-else") == null)
    println("Fares Blur core: ${supported.size} bilingual matches, ${rejected.size} refusals, dispatch, result and cancellation contracts passed.")
}

/** Contract checks for the local shield rules; uses plain `check` so scripts/check-core.sh can run it without JUnit. */
internal fun verifyShieldContracts() {
    // Domain canonicalisation.
    check(DomainRules.normalize("https://www.PornHub.com/some/path?next=1") == "pornhub.com")
    check(DomainRules.normalize("user@example.com:8443/login") == "example.com")
    check(DomainRules.normalize("*.sub.example.co.uk.") == "sub.example.co.uk")
    check(DomainRules.normalize("justaword") == null)
    check(DomainRules.normalize("[::1]") == null)
    check(DomainRules.normalize("bad_label!.com") == null)
    check(DomainRules.normalize("") == null)

    // Shipped suffixes cover subdomains; the user allow-list wins over everything.
    check(DomainRules.isBlocked("m.pornhub.com", emptySet(), emptySet()))
    check(DomainRules.isBlocked("VIDEOS.XVIDEOS.COM", emptySet(), emptySet()))
    check(!DomainRules.isBlocked("m.pornhub.com", emptySet(), setOf("pornhub.com")))
    check(!DomainRules.isBlocked("www.bbc.co.uk", emptySet(), emptySet()))

    // Generic tokens: exact labels only for short terms, so place names survive.
    check(DomainRules.isBlocked("sex.com", emptySet(), emptySet()))
    check(DomainRules.isBlocked("freeporn-clips.net", emptySet(), emptySet()))
    check(DomainRules.isBlocked("something.xxx", emptySet(), emptySet()))
    check(!DomainRules.isBlocked("essex.gov.uk", emptySet(), emptySet()))
    check(!DomainRules.isBlocked("sussex.ac.uk", emptySet(), emptySet()))
    check(!DomainRules.isBlocked("sexual-health.example.org", emptySet(), emptySet()))

    // User supplied domains.
    check(DomainRules.isBlocked("a.b.example-site.test", setOf("example-site.test"), emptySet()))
    check(!DomainRules.isBlocked("not-example-site.test", setOf("example-site.test"), emptySet()))

    // Domains found inside address-bar style text.
    val found = DomainRules.extractDomains("Now watching on www.pornhub.com/video?id=3 ok")
    check(found.any { DomainRules.isBlocked(it, emptySet(), emptySet()) })

    // Keyword text rules, including Arabic normalisation (tatweel/diacritics/hamza).
    check(TextRules.findBlockedKeyword("watch free xxx videos now") != null)
    check(TextRules.findBlockedKeyword("Best PORN sites 2026") != null)
    check(TextRules.findBlockedKeyword("Sussex university health guide") == null)
    check(TextRules.findBlockedKeyword("فيديو إباحي جديد") != null)
    check(TextRules.findBlockedKeyword("مـوقـع اباحي") != null)
    check(TextRules.findBlockedKeyword("أخبار الرياضة اليوم") == null)
    check(TextRules.findBlockedKeyword("custom phrase here", setOf("custom phrase")) != null)

    // Decisions never carry matched page text as a label.
    check(ShieldDecider.keywordInText("open this porn page", emptySet()) == ShieldDecision.Block(BlockCategory.TEXT))
    check(
        ShieldDecider.domainInText("visit pornhub.com now", emptySet(), emptySet()) ==
            ShieldDecision.Block(BlockCategory.DOMAIN, "pornhub.com")
    )
    check(
        ShieldDecider.foregroundApp("com.example.bad", setOf("com.example.bad")) ==
            ShieldDecision.Block(BlockCategory.APP, "com.example.bad")
    )
    check(ShieldDecider.foregroundApp("com.example.good", setOf("com.example.bad")) == ShieldDecision.Allow)
    check(ShieldDecider.keywordInText("hello secretword world", setOf("secretword")) == ShieldDecision.Block(BlockCategory.TEXT))

    // Skin-tone heuristic is a bounded fraction, not a magic oracle.
    val skin = 0xFFC68642.toInt()
    val black = 0xFF000000.toInt()
    check(SkinToneHeuristic.skinScore(IntArray(8) { skin }) == 1.0)
    check(SkinToneHeuristic.skinScore(IntArray(8) { black }) == 0.0)
    check(SkinToneHeuristic.skinScore(intArrayOf(skin, black)) == 0.5)
    check(!SkinToneHeuristic.isSuspicious(IntArray(16) { black }, ImageSensitivity.SENSITIVE))
    check(SkinToneHeuristic.isSuspicious(IntArray(16) { skin }, ImageSensitivity.LENIENT))
    println("Fares Blur shield: domain, keyword, decision and image-heuristic contracts passed.")
}
