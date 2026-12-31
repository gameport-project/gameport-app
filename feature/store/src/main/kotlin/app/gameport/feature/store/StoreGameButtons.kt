package app.gameport.feature.store

import app.gameport.core.designsystem.theme.Shapes
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import app.gameport.core.designsystem.component.ButtonKind
import app.gameport.core.designsystem.component.ConfirmDialog
import app.gameport.core.designsystem.component.GlassButton
import app.gameport.core.designsystem.component.PillButton
import app.gameport.core.designsystem.theme.CompatOrange
import app.gameport.core.designsystem.theme.Dimens
import app.gameport.core.model.StorePrice
import app.gameport.core.steam.FreeLicenseOutcome
import app.gameport.core.designsystem.R as DesignR

/** The way to Steam, the main action: the Steam mark and what the game costs, or "Free". Without a price, the words that say a page of Steam opens. */
@Composable
internal fun SteamButton(price: StorePrice?, onClick: () -> Unit) = SteamLabelButton(
    when (price) {
        StorePrice.Free -> stringResource(R.string.storegame_free)
        is StorePrice.Paid -> price.finalText()
        null -> null
    },
    ButtonKind.PRIMARY,
    onClick,
)

/** The same button with the words given: the price of a game, of an extra content, or "Free". */
@Composable
internal fun SteamLabelButton(price: String?, kind: ButtonKind, onClick: () -> Unit, modifier: Modifier = Modifier) {
    PillButton(
        label = if (price.isNullOrEmpty()) stringResource(R.string.storegame_open_steam) else stringResource(R.string.storegame_price_on_steam, price),
        icon = ImageVector.vectorResource(DesignR.drawable.ic_steam),
        onClick = onClick,
        modifier = modifier,
        kind = kind,
    )
}

/** A button whose mark turns while its request is under way. */
@Composable
internal fun BusyButton(label: String, icon: ImageVector, busy: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Color? = null, primary: Boolean = false) {
    val tinted = modifier.heightIn(min = Dimens.Control).then(if (accent == null) Modifier else Modifier.background(accent.copy(alpha = 0.18f), Shapes.Pill).border(1.dp, accent, Shapes.Pill))
    if (primary) {
        PillButton(label, icon, onClick, modifier, ButtonKind.PRIMARY)
        return
    }
    GlassButton(onClick = onClick, enabled = enabled, modifier = tinted, contentPadding = PaddingValues(horizontal = 16.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

/** What Steam said when it did not do what was asked, under the button or the name: the page does not claim more than Steam said. */
@Composable
internal fun OutcomeNote(text: Int?) {
    text?.let { Text(stringResource(it), style = MaterialTheme.typography.labelMedium, color = CompatOrange) }
}

/** The words for a request to add to the library that did not add. Null when there is nothing to say; [added] is what to say when it did. */
internal fun licenseNote(outcome: FreeLicenseOutcome?, added: Int? = null): Int? = when (outcome) {
    FreeLicenseOutcome.Added -> added
    FreeLicenseOutcome.NotFree -> R.string.storegame_add_not_free
    FreeLicenseOutcome.NotConnected -> R.string.storegame_add_not_connected
    FreeLicenseOutcome.Failed -> R.string.storegame_add_failed
    FreeLicenseOutcome.AlreadyOwned -> R.string.storegame_add_already
    null -> null
}

/** The account is only written to after the player confirms, in a window that names what is added. */
@Composable
internal fun AddFreeDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.storegame_add_title),
        text = stringResource(R.string.storegame_add_text, name),
        confirmLabel = stringResource(R.string.storegame_add_confirm),
        confirmIcon = Icons.Filled.LibraryAdd,
        dismissLabel = stringResource(R.string.storegame_add_cancel),
        dismissIcon = Icons.Filled.Close,
        onConfirm = { onDismiss(); onConfirm() },
        onDismiss = onDismiss,
    )
}

/** A column of a button with its note under it. */
@Composable
internal fun ButtonWithNote(note: Int?, button: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        button()
        OutcomeNote(note)
    }
}
