package id.botolarus.app

import android.app.Application
import id.botolarus.app.data.BotolDatabase
import id.botolarus.app.data.SecureStore
import id.botolarus.app.data.SettingsStore
import id.botolarus.app.dtn.DtnEngine

class BotolArusApp : Application() {
    lateinit var engine: DtnEngine
        private set

    override fun onCreate() {
        super.onCreate()
        val database = BotolDatabase(this)
        engine = DtnEngine(
            context = this,
            database = database,
            secureStore = SecureStore(this),
            settingsStore = SettingsStore(this),
        )
    }
}
