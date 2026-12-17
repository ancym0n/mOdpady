package pl.modpady.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.modpady.app.calendar.CalendarSyncManager
import pl.modpady.app.data.local.AppDatabase
import pl.modpady.app.data.preferences.UserPreferencesRepository
import pl.modpady.app.data.remote.BydgoszczProNaturaClient
import pl.modpady.app.data.remote.EcoHarmonogramClient
import pl.modpady.app.data.remote.GliwiceXlsxClient
import pl.modpady.app.data.remote.GoogleAddressResolver
import pl.modpady.app.data.remote.LublinKomEkoClient
import pl.modpady.app.data.remote.PiasecznoClient
import pl.modpady.app.data.remote.SmiecioPlanClient
import pl.modpady.app.data.remote.SosnowiecRemondisClient
import pl.modpady.app.data.remote.TorunMpoClient
import pl.modpady.app.data.remote.Warszawa19115Client
import pl.modpady.app.data.remote.WroclawEkosystemClient
import pl.modpady.app.data.repository.WasteRepository
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.notifications.NotificationHelper
import pl.modpady.app.notifications.ReminderScheduler
import pl.modpady.app.worker.SyncWorkScheduler

class MOdpadyApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: AppDatabase
        private set
    lateinit var preferencesRepository: UserPreferencesRepository
        private set
    lateinit var repository: WasteRepository
        private set

    override fun onCreate() {
        super.onCreate()

        AppStringsRepository.init(this)
        NotificationHelper.ensureChannels(this)
        database = AppDatabase.getInstance(this)
        preferencesRepository = UserPreferencesRepository(this)
        val client = Warszawa19115Client()
        val wroclawClient = WroclawEkosystemClient()
        val ecoClient = EcoHarmonogramClient()
        val smiecioPlanClient = SmiecioPlanClient()
        val bydgoszczClient = BydgoszczProNaturaClient()
        val torunClient = TorunMpoClient()
        val sosnowiecClient = SosnowiecRemondisClient()
        val lublinClient = LublinKomEkoClient()
        val gliwiceClient = GliwiceXlsxClient()
        val piasecznoClient = PiasecznoClient()
        val addressResolver = GoogleAddressResolver(
            warszawa19115Client = client,
            googleApiKey = BuildConfig.GOOGLE_PLACES_API_KEY,
            wroclawClient = wroclawClient,
            ecoClient = ecoClient,
            smiecioPlanClient = smiecioPlanClient,
            bydgoszczClient = bydgoszczClient,
            torunClient = torunClient,
            sosnowiecClient = sosnowiecClient,
            lublinClient = lublinClient,
            gliwiceClient = gliwiceClient,
            piasecznoClient = piasecznoClient,
        )
        val calendarManager = CalendarSyncManager(this, database)

        repository = WasteRepository(
            context = this,
            db = database,
            prefsRepo = preferencesRepository,
            client = client,
            addressResolver = addressResolver,
            calendarSyncManager = calendarManager,
            wroclawClient = wroclawClient,
            ecoClient = ecoClient,
            smiecioPlanClient = smiecioPlanClient,
            bydgoszczClient = bydgoszczClient,
            torunClient = torunClient,
            sosnowiecClient = sosnowiecClient,
            lublinClient = lublinClient,
            gliwiceClient = gliwiceClient,
            piasecznoClient = piasecznoClient,
        )

        appScope.launch {
            repository.ensureDefaultsSeeded()
            val prefs = preferencesRepository.current()
            AppStringsRepository.applyLanguage(this@MOdpadyApp, prefs.appLanguage)
            NotificationHelper.ensureChannels(this@MOdpadyApp)
            SyncWorkScheduler.schedulePeriodicSync(this@MOdpadyApp, prefs.syncIntervalHours)
            ReminderScheduler.rescheduleNextReminders(this@MOdpadyApp)
        }
    }
}
