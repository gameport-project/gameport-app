package app.gameport.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.graphics.vector.ImageVector
import app.gameport.core.designsystem.shell.TourIds

internal enum class Category(val title: Int, val icon: ImageVector) {
    ACCOUNT(R.string.settings_category_account, Icons.Filled.Person),
    DOWNLOADS(R.string.settings_category_downloads, Icons.Filled.Download),
    APPEARANCE(R.string.settings_category_appearance, Icons.Filled.Brush),
    HOME(R.string.settings_category_home, Icons.Filled.Home),
    LANGUAGE(R.string.settings_category_language, Icons.Filled.Language),
    UPDATES(R.string.settings_category_updates, Icons.Filled.Sync),
    MANAGE(R.string.settings_category_manage, Icons.Filled.Storage),
    GAMES(R.string.settings_category_games, Icons.Filled.Height),
    PERFORMANCE(R.string.settings_category_performance, Icons.Filled.Speed),
    HIDDEN(R.string.settings_category_hidden, Icons.Filled.VisibilityOff),
    INCOMPATIBLE(R.string.settings_category_incompatible, Icons.Filled.Warning),
    HELP(R.string.settings_category_help, Icons.AutoMirrored.Filled.HelpOutline),
}

internal fun tourIdOf(entry: Category): String = when (entry) {
    Category.APPEARANCE -> TourIds.SETTINGS_APPEARANCE_ITEM
    Category.HELP -> TourIds.SETTINGS_HELP_ITEM
    else -> "settings_item_" + entry.name
}
