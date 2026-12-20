package com.litera.app.domain.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent

fun interface NetworkConnectivityChecker {
    fun isOnline(): Boolean
}

@Module
@InstallIn(SingletonComponent::class)
object ConnectivityModule {
    @Provides
    fun provideConnectivityChecker(@ApplicationContext context: Context): NetworkConnectivityChecker {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return NetworkConnectivityChecker {
            manager?.getNetworkCapabilities(manager.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
    }
}
