package com.maheshsharan.tel2what.di

import android.content.Context
import com.maheshsharan.tel2what.BuildConfig
import com.maheshsharan.tel2what.data.local.AppDatabase
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.data.network.FileDownloader
import com.maheshsharan.tel2what.data.network.ProxyAuthManager
import com.maheshsharan.tel2what.data.network.TelegramBotApi
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.engine.StickerConversionEngine
import com.maheshsharan.tel2what.service.ConversionManager
import com.maheshsharan.tel2what.update.AppUpdateManager
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Application-scoped dependency container.
 * Centralizes shared OkHttpClient, ECDSA ProxyAuthManager, Room database, Repository, and ConversionManager.
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val okHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 16
            maxRequestsPerHost = 16
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .build()
    }

    val proxyAuthManager: ProxyAuthManager by lazy {
        ProxyAuthManager(appContext, okHttpClient, BuildConfig.PROXY_BASE_URL)
    }

    val database: AppDatabase by lazy {
        AppDatabase.getDatabase(appContext)
    }

    val telegramBotApi: TelegramBotApi by lazy {
        TelegramBotApi(okHttpClient, proxyAuthManager)
    }

    val fileDownloader: FileDownloader by lazy {
        FileDownloader(okHttpClient, proxyAuthManager)
    }

    val repository: StickerRepository by lazy {
        StickerRepository(
            stickerDao = database.stickerDao(),
            telegramBotApi = telegramBotApi,
            fileDownloader = fileDownloader,
            conversionEngine = conversionEngine
        )
    }

    val preferences: AppPreferences by lazy {
        AppPreferences(appContext)
    }

    val conversionEngine: StickerConversionEngine by lazy {
        StickerConversionEngine(appContext)
    }

    val conversionManager: ConversionManager by lazy {
        ConversionManager(appContext, repository, conversionEngine, preferences)
    }

    val updateManager: AppUpdateManager by lazy {
        AppUpdateManager(appContext, okHttpClient, preferences)
    }
}
