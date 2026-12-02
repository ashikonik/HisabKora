package com.hisabkora.app.data.network

import com.hisabkora.app.BuildConfig
import com.hisabkora.app.data.api.HisabKoraApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * Networking primitives. Lives in `SingletonComponent` because a single
 * OkHttp client should back the whole process — pooling connections,
 * sharing the dispatcher.
 *
 * Logging is BASIC in debug builds, NONE in release. BASIC records the
 * method, URL, status, and byte count but never the body — the bearer
 * token rides on the `Authorization` header of every sync request, and
 * BODY-level logging would land it in the user's logcat.
 *
 * Read-timeouts are intentionally loose for `/sync`. The backend
 * performs at most 500 inserts in one round-trip and the user is
 * unlikely to notice 30 seconds, but a cold disk-backed pg instance
 * on first boot can take that long to warm up.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        // The wire uses ISO 8601 strings; we don't want the default
        // strict mode rejecting them on a minor field-order wiggle.
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        authInterceptor: AuthInterceptor,
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                // BASIC keeps the URL + status + bytes, never the body.
                // BODY would land the JWT in logcat — unacceptable.
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        client: OkHttpClient,
        json: Json,
    ): Retrofit {
        val contentType = "application/json".toMediaType()
        return Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
    }

    /**
     * The typed API surface. Created from the shared [Retrofit] instance
     * so the connection pool, the auth interceptor, and the Json format
     * are all shared — building a second Retrofit here would mean a
     * second OkHttp dispatcher and a second set of connections.
     */
    @Provides
    @Singleton
    fun provideHisabKoraApi(retrofit: Retrofit): HisabKoraApi =
        retrofit.create(HisabKoraApi::class.java)
}
