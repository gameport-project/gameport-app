package app.gameport.core.designsystem.component

import app.gameport.core.model.ExtraPlanItem
import app.gameport.core.model.InstallStage

/**
 * Where each extra content chosen for an install stands. The ones in the game's own download are in place as soon as that download is over (whatever step follows it). The others are
 * fetched on their own, one after the other, once the game is installed: [extraIndex] is the place, counting from 1 among those, of the one being fetched now (what the state of the
 * install says), or null while none is; the ones before it are in place, the ones after it wait. The order of [extras] is kept.
 */
fun extraStands(extras: List<ExtraPlanItem>, stage: InstallStage, extraIndex: Int?): List<Pair<ExtraPlanItem, Stand>> {
    val separate = extras.filter { !it.withGame }
    return extras.map { item ->
        item to when {
            item.withGame -> if (stage == InstallStage.DOWNLOAD) Stand.WAITING else Stand.DONE
            extraIndex == null -> Stand.WAITING
            else -> {
                val place = separate.indexOf(item) + 1
                when {
                    place < extraIndex -> Stand.DONE
                    place == extraIndex -> Stand.ACTIVE
                    else -> Stand.WAITING
                }
            }
        }
    }
}
