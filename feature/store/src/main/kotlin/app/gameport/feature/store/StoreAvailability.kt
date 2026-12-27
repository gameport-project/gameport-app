package app.gameport.feature.store

import androidx.annotation.StringRes
import app.gameport.core.model.AndroidApp
import app.gameport.core.model.Withdrawal

/** What the cards say of a game that cannot be installed from the list: it is to come, or what is gone of it. Null for a game that can. */
@StringRes
internal fun AndroidApp.unavailableChip(): Int? = when (withdrawal) {
    Withdrawal.STORE -> R.string.store_chip_gone_store
    Withdrawal.ANDROID -> R.string.store_chip_gone_android
    Withdrawal.BOTH -> R.string.store_chip_gone_both
    Withdrawal.UNKNOWN -> R.string.store_chip_gone
    null -> R.string.store_chip_future.takeIf { isComing }
}

/** The same on the page of the game, in full. */
@StringRes
internal fun AndroidApp.unavailableLabel(): Int? = when (withdrawal) {
    Withdrawal.STORE -> R.string.storegame_gone_store
    Withdrawal.ANDROID -> R.string.storegame_gone_android
    Withdrawal.BOTH -> R.string.storegame_gone_both
    Withdrawal.UNKNOWN -> R.string.storegame_gone
    null -> R.string.storegame_future.takeIf { isComing }
}

/** False when the catalog saw the store page of the game go. */
internal val AndroidApp.hasStorePage: Boolean get() = withdrawal != Withdrawal.STORE && withdrawal != Withdrawal.BOTH
