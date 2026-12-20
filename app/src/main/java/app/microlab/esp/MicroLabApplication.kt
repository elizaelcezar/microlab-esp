package app.microlab.esp

import android.app.Application
import app.microlab.esp.diag.Diagnostics

class MicroLabApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Diagnostics.init(this)
    }
}
