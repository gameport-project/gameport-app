package app.gameport.feature.store

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import app.gameport.core.designsystem.shell.HeaderActions
import app.gameport.core.designsystem.shell.TourHelpButton
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.TourKind

/** The help button of a page of the store, in the header, of the size of the buttons around it. */
@Composable
internal fun StoreHelpAction(kind: TourKind) {
    val compact = LocalConfiguration.current.screenWidthDp < Dimens.CompactWidth.value
    val size = if (compact) Dimens.HeaderButtonCompact else Dimens.HeaderButton
    HeaderActions { TourHelpButton(kind, Modifier.size(size)) }
}
