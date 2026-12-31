package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AirlineSeatReclineNormal
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.ui.graphics.vector.ImageVector
import app.gameport.core.designsystem.shell.TourIds

/** The pages of the settings, each with what it says of itself under its title, when its first card does not say it already. */
internal enum class Category(val title: Int, val icon: ImageVector, val description: Int? = null) {
    ACCOUNT(R.string.settings_category_account, Icons.Outlined.Person),
    DOWNLOADS(R.string.settings_category_downloads, Icons.Outlined.FileDownload),
    APPEARANCE(R.string.settings_category_appearance, Icons.Outlined.Brush),
    HOME(R.string.settings_category_home, Icons.Outlined.Home, R.string.settings_home_description),
    LANGUAGE(R.string.settings_category_language, Icons.Outlined.Language),
    UPDATES(R.string.settings_category_updates, Icons.Outlined.Sync, R.string.settings_updates_description),
    MANAGE(R.string.settings_category_manage, Icons.Outlined.Storage),
    GAMES(R.string.settings_category_games, Icons.Outlined.AirlineSeatReclineNormal, R.string.settings_games_description),
    PERFORMANCE(R.string.settings_category_performance, Icons.Outlined.Speed, R.string.settings_performance_description),
    HIDDEN(R.string.settings_category_hidden, Icons.Outlined.VisibilityOff, R.string.settings_hidden_description),
    INCOMPATIBLE(R.string.settings_category_incompatible, Icons.Outlined.WarningAmber, R.string.settings_incompatible_description),
    HELP(R.string.settings_category_help, Icons.AutoMirrored.Outlined.HelpOutline, R.string.help_description),
}

internal fun tourIdOf(entry: Category): String = when (entry) {
    Category.APPEARANCE -> TourIds.SETTINGS_APPEARANCE_ITEM
    Category.HELP -> TourIds.SETTINGS_HELP_ITEM
    else -> "settings_item_" + entry.name
}
