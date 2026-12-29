package app.gameport.core.steam.session

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Who was last signed in, kept so GamePort can show the library and start games without reaching Steam. */
data class CachedIdentity(val steamId: Long, val displayName: String) {
    /** The account id the library cache is keyed by: the lower 32 bits of the SteamID. */
    val accountId: Long get() = steamId and 0xFFFFFFFFL
}

/** The last signed-in identity, and whether the player chose offline mode. Both are cleared on sign-out. */
@Singleton
class SteamIdentityStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _offlineMode = MutableStateFlow(prefs.getBoolean(KEY_OFFLINE, false))

    /** True when the player asked GamePort not to contact Steam. */
    val offlineMode: StateFlow<Boolean> = _offlineMode.asStateFlow()

    fun setOfflineMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OFFLINE, enabled).apply()
        _offlineMode.value = enabled
    }

    fun identity(): CachedIdentity? {
        val steamId = prefs.getLong(KEY_STEAM_ID, 0L).takeIf { it != 0L } ?: return null
        return CachedIdentity(steamId, prefs.getString(KEY_NAME, "").orEmpty())
    }

    fun save(identity: CachedIdentity) {
        prefs.edit().putLong(KEY_STEAM_ID, identity.steamId).putString(KEY_NAME, identity.displayName).apply()
    }

    /**
     * The number that tells this connection from the account's others on the same network, or null for the usual one, made from the address of the device. Steam's own client uses that one
     * too: with both on one device, each sign-in would close the other's.
     */
    fun ownLoginId(): Int? = prefs.getInt(KEY_LOGIN_ID, 0).takeIf { it != 0 }

    fun makeOwnLoginId() {
        if (ownLoginId() == null) prefs.edit().putInt(KEY_LOGIN_ID, java.security.SecureRandom().nextInt(Int.MAX_VALUE - 1) + 1).commit()
    }

    fun clear() {
        prefs.edit().clear().apply()
        _offlineMode.value = false
    }

    companion object {
        /** The display name kept from the last sign-in, read with nothing of the app built: the crash log takes it out of its entries. */
        fun displayNameOf(context: Context): String? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }

        private const val PREFS = "gameport_steam_identity"
        private const val KEY_OFFLINE = "offline_mode"
        private const val KEY_STEAM_ID = "steam_id"
        private const val KEY_NAME = "display_name"
        private const val KEY_LOGIN_ID = "own_login_id"
    }
}
