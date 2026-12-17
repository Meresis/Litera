package com.litera.app.di

import com.litera.app.BuildConfig
import com.litera.app.data.local.AndroidKeystoreAudiobookshelfSecretStore
import com.litera.app.data.local.AudiobookshelfSecretStore
import com.litera.app.data.remote.BnfSruApi
import com.litera.app.data.remote.GoogleBooksApi
import com.litera.app.data.remote.OpenLibraryApi
import com.litera.app.data.remote.ResalePriceEstimatorImpl
import com.litera.app.data.remote.MetadataCascadeRepositoryImpl
import com.litera.app.data.remote.audiobookshelf.AudiobookshelfClient
import com.litera.app.data.remote.audiobookshelf.OkHttpAudiobookshelfClient
import com.litera.app.data.remote.drive.GitHubReleasesApi
import com.litera.app.data.remote.drive.GoogleDriveApi
import com.litera.app.data.repository.BackupRepositoryImpl
import com.litera.app.data.repository.BookRepositoryImpl
import com.litera.app.data.repository.SagaRepositoryImpl
import com.litera.app.domain.util.HttpsEnforcementPolicy
import com.litera.app.domain.repository.BackupRepository
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.MetadataRepository
import com.litera.app.domain.repository.ResalePriceEstimator
import com.litera.app.domain.repository.SagaRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC
            else HttpLoggingInterceptor.Level.NONE
        }
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val reqUrl = original.url.toString()
                if (!HttpsEnforcementPolicy.isUrlAllowed(reqUrl)) {
                    throw java.io.IOException("Cleartext HTTP blocked for non-local host: ${original.url.host}")
                }
                val reqBuilder = original.newBuilder()
                if (original.header("User-Agent") == null) {
                    reqBuilder.header("User-Agent", "LiteraAndroid/${BuildConfig.VERSION_NAME} (Personal Library App)")
                }
                chain.proceed(reqBuilder.build())
            }
            .addInterceptor(logging)
            .build()
    }

    @Provides
    @Singleton
    fun provideGoogleBooksApi(client: OkHttpClient): GoogleBooksApi {
        return Retrofit.Builder()
            .baseUrl("https://www.googleapis.com/books/v1/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GoogleBooksApi::class.java)
    }

    @Provides
    @Singleton
    fun provideOpenLibraryApi(client: OkHttpClient): OpenLibraryApi {
        return Retrofit.Builder()
            .baseUrl("https://openlibrary.org/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OpenLibraryApi::class.java)
    }

    @Provides
    @Singleton
    fun provideBnfSruApi(client: OkHttpClient): BnfSruApi {
        return Retrofit.Builder()
            .baseUrl("https://catalogue.bnf.fr/api/")
            .client(client)
            .addConverterFactory(ScalarsConverterFactory.create())
            .build()
            .create(BnfSruApi::class.java)
    }

    @Provides
    @Singleton
    fun provideGoogleDriveApi(client: OkHttpClient): GoogleDriveApi {
        return Retrofit.Builder()
            .baseUrl("https://www.googleapis.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GoogleDriveApi::class.java)
    }

    @Provides
    @Singleton
    fun provideGitHubReleasesApi(client: OkHttpClient): GitHubReleasesApi {
        return Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(client)
            .addConverterFactory(ScalarsConverterFactory.create())
            .build()
            .create(GitHubReleasesApi::class.java)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindBookRepository(impl: BookRepositoryImpl): BookRepository

    @Binds
    @Singleton
    abstract fun bindMetadataRepository(impl: MetadataCascadeRepositoryImpl): MetadataRepository

    @Binds
    @Singleton
    abstract fun bindResalePriceEstimator(impl: ResalePriceEstimatorImpl): ResalePriceEstimator

    @Binds
    @Singleton
    abstract fun bindBackupRepository(impl: BackupRepositoryImpl): BackupRepository

    @Binds
    @Singleton
    abstract fun bindSagaRepository(impl: SagaRepositoryImpl): SagaRepository

    @Binds
    @Singleton
    abstract fun bindAudiobookshelfSecretStore(
        impl: AndroidKeystoreAudiobookshelfSecretStore
    ): AudiobookshelfSecretStore

    @Binds
    @Singleton
    abstract fun bindAudiobookshelfClient(
        impl: OkHttpAudiobookshelfClient
    ): AudiobookshelfClient
}
