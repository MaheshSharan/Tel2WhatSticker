package com.maheshsharan.tel2what.di

import android.content.Context
import com.maheshsharan.tel2what.data.local.AppDatabase
import com.maheshsharan.tel2what.data.network.FileDownloader
import com.maheshsharan.tel2what.data.network.TelegramBotApi
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.engine.StickerConversionEngine
import com.maheshsharan.tel2what.service.ConversionManager
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Application-scoped dependency container.
 * Centralizes shared instances of OkHttpClient, Room database, Repository, and ConversionEngine.
 */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
            .build()
    }

    val database: AppDatabase by lazy {
        AppDatabase.getDatabase(appContext)
    }

    val telegramBotApi: TelegramBotApi by lazy {
        TelegramBotApi(okHttpClient)
    }

    val fileDownloader: FileDownloader by lazy {
        FileDownloader(okHttpClient)
    }

    val repository: StickerRepository by lazy {
        StickerRepository(
            stickerDao = database.stickerDao(),
            telegramBotApi = telegramBotApi,
            fileDownloader = fileDownloader
        )
    }

    val conversionEngine: StickerConversionEngine by lazy {
        StickerConversionEngine(appContext)
    }

    val conversionManager: ConversionManager by lazy {
        ConversionManager(appContext, repository, conversionEngine)
    }
}
