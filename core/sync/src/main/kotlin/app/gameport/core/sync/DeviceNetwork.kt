package app.gameport.core.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log

/** The device has a connection that reaches the internet (it does not say that Steam can be reached). */
internal fun Context.hasNetwork(): Boolean = runCatching {
    val manager = getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
    val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return@runCatching false) ?: return@runCatching false
    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    // A device that does not say is a device that is not known to have a network: the answer then says nothing about the offline mode.
}.onFailure { Log.w("GPVerdict", "the state of the network could not be read", it) }.getOrDefault(false)
