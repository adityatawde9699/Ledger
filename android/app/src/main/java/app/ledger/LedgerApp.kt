package app.ledger

import android.app.Application
import app.ledger.auth.AuthManager
import app.ledger.core.Api
import app.ledger.core.OfflineQueue
import app.ledger.core.SessionStore
import app.ledger.sms.SmsSettings

/** App-wide singletons; small enough that a DI framework would only add weight. */
class LedgerApp : Application() {
    lateinit var api: Api
        private set
    lateinit var auth: AuthManager
        private set
    lateinit var sms: SmsSettings
        private set
    lateinit var offline: OfflineQueue
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        api = Api(BuildConfig.API_BASE)
        auth = AuthManager(api, SessionStore(this))
        api.authority = auth
        sms = SmsSettings(this)
        offline = OfflineQueue(this)
        auth.restore()
    }

    companion object {
        lateinit var instance: LedgerApp
            private set
    }
}
