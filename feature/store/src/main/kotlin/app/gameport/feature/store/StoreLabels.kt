package app.gameport.feature.store

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.gameport.core.model.AndroidApp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** "12 of 200 games" while the list is narrowed, "200 games with an Android version" otherwise. */
@Composable
internal fun countText(state: StoreUiState.Content): String = when {
    state.total == 0 -> ""
    state.query.isNotBlank() || !state.filters.isEmpty -> pluralStringResource(R.plurals.store_count_filtered, state.apps.size, state.apps.size, state.total)
    else -> pluralStringResource(R.plurals.store_count, state.total, state.total)
}

/** The name of an order, as the menu says it. */
@Composable
internal fun sortName(sort: StoreSort): String = stringResource(
    when (sort) {
        StoreSort.DEFAULT -> R.string.store_sort_default
        StoreSort.NAME -> R.string.store_sort_name
        StoreSort.RATING -> R.string.store_sort_rating
        StoreSort.POPULAR -> R.string.store_sort_popular
        StoreSort.RELEASE -> R.string.store_sort_release
        StoreSort.PRICE -> R.string.store_sort_price
        StoreSort.PRICE_DESC -> R.string.store_sort_price_desc
        StoreSort.DISCOUNT -> R.string.store_sort_discount
    },
)

/** The figure a game is placed by, when the card does not show it already: its release, its reviews, its share of positive ones. */
@Composable
internal fun sortValueOf(app: AndroidApp, sort: StoreSort): String? = when (sort) {
    StoreSort.RELEASE -> app.release?.let(::dateOf)
    StoreSort.POPULAR -> app.reviewCount?.let { stringResource(R.string.storegame_reviews_count, it) }
    StoreSort.RATING -> app.reviewPercent?.let { "$it %" }
    else -> null
}

/** The name of a kind of app, in the plural, in the language of the device. */
@Composable
internal fun typeName(type: String): String = stringResource(
    when (type) {
        "game" -> R.string.store_type_game
        "demo" -> R.string.store_type_demo
        "beta" -> R.string.store_type_beta
        "application" -> R.string.store_type_application
        else -> R.string.store_type_other
    },
)

/** A language in the words of the device: "français" for `fr`, "portugais (Brésil)" for `pt-BR`. */
internal fun languageName(code: String): String =
    Locale.forLanguageTag(code).getDisplayName(Locale.getDefault()).replaceFirstChar { it.uppercase() }

internal fun dateOf(iso: String): String? = runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrNull()

internal fun platformName(code: String) = when (code) {
    "windows" -> "Windows"
    "macos" -> "macOS"
    "linux" -> "Linux"
    "android" -> "Android"
    else -> code
}
