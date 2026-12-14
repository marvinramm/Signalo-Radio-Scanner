package app.signalo

import android.app.Application
import android.content.Context
import app.signalo.locator.Compass
import app.signalo.locator.Locator
import app.signalo.scan.BleScanner
import app.signalo.scan.CellScanner
import app.signalo.scan.GnssScanner
import app.signalo.scan.WifiScanner
import app.signalo.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val ble = BleScanner(context, scope).apply { setClassic(Settings.current.bleClassicOnStart) }
    val wifi = WifiScanner(context, scope).apply { setFast(Settings.current.wifiFastOnStart) }
    val cell = CellScanner(context, scope)
    val gnss = GnssScanner(context)
    val compass = Compass(context)
    val locator = Locator(context, scope, ble, wifi, cell, gnss, compass)
}

class SignaloApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        container = AppContainer(this)
    }
}
