package dev.pambudi.protol

import android.app.Application
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.engine.Notifier

class ProtolApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppStore.init(this)
        Notifier.ensureChannel(this)
    }
}
