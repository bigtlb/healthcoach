package com.lbthomas.healthcoach.core.di


import app.cash.sqldelight.db.SqlDriver
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.database.DriverFactory
import com.lbthomas.healthcoach.core.database.createDatabaseForDriver
import com.lbthomas.healthcoach.core.database.notifyDatabaseQueriesChanged
import com.lbthomas.healthcoach.core.sync.SyncEngine
import com.lbthomas.healthcoach.core.sync.p2p.PeerServerManager
import com.lbthomas.healthcoach.features.bloodpressure.data.BloodPressureRepository
import com.lbthomas.healthcoach.features.bloodpressure.ui.BloodPressureViewModel
import com.lbthomas.healthcoach.features.foodjournal.FoodJournalViewModel
import com.lbthomas.healthcoach.features.foodjournal.data.FoodJournalRepository
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearcher
import com.lbthomas.healthcoach.features.foodjournal.data.OpenFoodFactsAdapter
import com.lbthomas.healthcoach.features.foodjournal.data.UsdaFoodDataAdapter
import com.lbthomas.healthcoach.features.foodjournal.data.resolveUsdaApiKey
import com.lbthomas.healthcoach.features.profile.ProfileViewModel
import com.lbthomas.healthcoach.features.profile.data.ProfileRepository
import com.lbthomas.healthcoach.features.settings.SettingsViewModel
import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import com.lbthomas.healthcoach.features.share.ShareViewModel
import com.lbthomas.healthcoach.features.sync.SyncViewModel
import com.lbthomas.healthcoach.features.weight.WeightViewModel
import com.lbthomas.healthcoach.features.weight.data.WeightRepository
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module

expect val platformModule: Module
expect fun KoinApplication.configurePlatformContext(context: Any?)

val appModule = module {
    includes(platformModule)
    single<SqlDriver> { get<DriverFactory>().createDriver() }
    single<Database> { createDatabaseForDriver(get(), get<DriverFactory>()) }

    single { SettingsStore(get(named("settingsFile"))) }
    factory {
        SettingsViewModel(
            persistence = get(),
            peerServerManager = getOrNull(),
            discoveryAdvertiser = getOrNull(),
            discoveryBrowser = getOrNull(),
            syncEngine = getOrNull(),
            driverFactory = getOrNull(),
            sqlDriver = getOrNull(),
            onlineFoodSearcher = getOrNull()
        )
    }

    single { WeightRepository(get()) }
    factory { WeightViewModel(repository = get()) }

    single { BloodPressureRepository(get()) }
    factory { BloodPressureViewModel(repository = get()) }

    single { FoodJournalRepository(database = get(), driverFactory = get(), sqlDriver = get()) }
    single { HttpClient(CIO) }
    single {
        val settingsStore: SettingsStore = get()
        OpenFoodFactsAdapter(
            client = get(),
            detailedSearchLoggingEnabled = { settingsStore.settings.value.onlineSearch.detailedSearchLogging }
        )
    }
    single {
        val settingsStore: SettingsStore = get()
        UsdaFoodDataAdapter(
            client = get(),
            apiKeyProvider = { resolveUsdaApiKey(settingsStore.settings.value.onlineSearch.usdaApiKey) },
            detailedSearchLoggingEnabled = { settingsStore.settings.value.onlineSearch.detailedSearchLogging }
        )
    }
    single {
        OnlineFoodSearcher(
            settingsStore = get(),
            adapters = listOf(get<OpenFoodFactsAdapter>(), get<UsdaFoodDataAdapter>())
        )
    }
    factory { FoodJournalViewModel(repository = get(), onlineFoodSearcher = get()) }

    single { ProfileRepository(database = get(), weightRepository = get()) }
    factory { ProfileViewModel(repository = get(), settingsStore = get()) }

    single { SyncEngine(localDatabase = get(), driverFactory = get(), settingsStore = get(), discoveryBrowser = getOrNull()) }
    single { SyncViewModel(syncEngine = get(), settingsStore = get()) }
    single { ShareViewModel(weightViewModel = get(), settingsViewModel = get()) }
    single {
        val driver: SqlDriver = get()
        PeerServerManager(driverFactory = get(), settingsStore = get()).apply {
            onDatabaseReset = {
                driver.notifyDatabaseQueriesChanged()
            }
        }
    }
}
