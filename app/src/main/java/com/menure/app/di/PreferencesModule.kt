package com.menure.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.menure.app.data.preferences.AndroidKeyStoreCryptoManager
import com.menure.app.data.preferences.CryptoManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.authPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "menure_auth_prefs",
)

@Module
@InstallIn(SingletonComponent::class)
abstract class PreferencesModule {

    @Binds
    @Singleton
    abstract fun bindCryptoManager(impl: AndroidKeyStoreCryptoManager): CryptoManager

    companion object {
        @Provides
        @Singleton
        fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
            context.authPreferencesDataStore
    }
}
