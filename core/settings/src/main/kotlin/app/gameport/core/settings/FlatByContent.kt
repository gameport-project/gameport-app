package app.gameport.core.settings

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The games found to be flat by what their files hold (no native code, nothing that asks for VR): whatever Steam says of them, they are listed with the flat games and start in a
 * normal window. It is read again for every version of a game, so a later version that brings VR is a VR game again. [checked] remembers the version code each game was looked at with.
 */
@Singleton
class FlatByContent @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("gameport_flat_by_content", Context.MODE_PRIVATE)
    private val _games = MutableStateFlow(prefs.getStringSet(FLAT, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet())

    /** The games found to be flat. */
    val games: StateFlow<Set<Int>> = _games.asStateFlow()

    fun isFlat(appId: Int): Boolean = appId in _games.value

    /** The version code [appId] was looked at with, or null when it never was. */
    fun checkedVersion(appId: Int): Long? = prefs.getLong(key(appId), -1L).takeIf { it >= 0 }

    /** What was found for [appId] at [versionCode] (0 when it is not known yet: the game is then looked at again). */
    fun record(appId: Int, flat: Boolean, versionCode: Long) {
        val updated = if (flat) _games.value + appId else _games.value - appId
        prefs.edit().putStringSet(FLAT, updated.map(Int::toString).toSet()).putLong(key(appId), versionCode.coerceAtLeast(0)).apply()
        _games.value = updated
    }

    /** What was kept is only worth what the rule that found it was: a rule that changes ([RULE]) has every game looked at again. */
    private fun key(appId: Int) = "r${RULE}v$appId"

    private companion object {
        const val FLAT = "flat"

        /** Raised each time the rule of app.gameport.core.patch.NoVrCode changes what it answers. */
        const val RULE = 3
    }
}
