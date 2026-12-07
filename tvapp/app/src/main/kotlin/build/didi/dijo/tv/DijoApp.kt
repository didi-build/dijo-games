package build.didi.dijo.tv

import android.app.Application
import build.didi.dijo.tv.update.AppUpdates

/** Process start: the update check runs now (the most important one), then every 12 h. */
class DijoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppUpdates.start(this)
    }
}
