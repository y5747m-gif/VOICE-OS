package ai.faresblur

import android.app.Application
import ai.faresblur.settings.SettingsStore
import ai.faresblur.shield.ShieldStore

class FaresBlurApplication : Application() {
    internal val settings by lazy { SettingsStore(this) }
    internal val shield by lazy { ShieldStore(this) }
}
