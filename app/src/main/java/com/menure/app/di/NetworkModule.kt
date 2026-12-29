package com.menure.app.di

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.menure.app.BuildConfig
import com.menure.app.data.preferences.AudioPreferencesDataStore
import com.menure.app.data.preferences.AuthDataStore
import com.menure.app.data.remote.api.SubsonicApi
import com.menure.app.data.remote.interceptor.SubsonicAuthInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun provideSubsonicAuthInterceptor(
        @ApplicationContext context: Context,
        authDataStore: AuthDataStore,
        audioPreferences: AudioPreferencesDataStore,
    ): SubsonicAuthInterceptor = SubsonicAuthInterceptor(
        credentialsProvider = { authDataStore.getCredentials() },
        cachedCredentialsProvider = { authDataStore.getCachedCredentials() },
        streamQualityProvider = {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            val isUnmeteredWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            if (isUnmeteredWifi) {
                audioPreferences.currentWifiQuality
            } else {
                audioPreferences.currentMobileQuality
            }
        },
    )

    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: SubsonicAuthInterceptor,
    ): OkHttpClient {
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 12
        }
        val builder = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .addInterceptor(authInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)

        if (BuildConfig.DEBUG) {
            val sensitiveParamRegex = Regex("([?&](?:u|t|s|p)=)[^&\\s]+")
            val logging = HttpLoggingInterceptor { message ->
                val redacted = sensitiveParamRegex.replace(message, "$1REDACTED")
                HttpLoggingInterceptor.Logger.DEFAULT.log(redacted)
            }.apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            builder.addInterceptor(logging)
        }

        return builder.build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        okHttpClient: OkHttpClient,
        json: Json,
    ): Retrofit {
        val contentType = "application/json".toMediaType()
        return Retrofit.Builder()
            // Placeholder base URL; overridden per request by SubsonicAuthInterceptor
            .baseUrl("https://localhost/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
    }

    @Provides
    @Singleton
    fun provideSubsonicApi(retrofit: Retrofit): SubsonicApi =
        retrofit.create(SubsonicApi::class.java)
}
