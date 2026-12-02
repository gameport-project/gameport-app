package app.gameport.core.sync

import app.gameport.core.steam.KnownAndroidApps
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The scan of the account reads first the apps the catalogue says have an Android build (see [KnownAndroidApps]). */
@Module
@InstallIn(SingletonComponent::class)
object KnownAppsModule {
    @Provides
    fun knownAndroidApps(catalog: AndroidCatalogRepository): KnownAndroidApps = KnownAndroidApps { catalog.knownAppIds() }
}
