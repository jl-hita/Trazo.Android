package com.trazo.android.ui.share

/** A figure on a card. [load] marks weights and volumes, which the user can leave out. */
data class ShareFigure(val label: String, val value: String, val load: Boolean = false)

/** Everything a card could say. What it does say is chosen by the user (see [cardOf]); nothing personal is in here. */
data class ShareSource(
    val headline: String,
    val date: String? = null,
    val figures: List<ShareFigure> = emptyList(),
    /** Exercise names. */
    val names: List<String> = emptyList()
)

data class ShareOptions(val dates: Boolean = true, val names: Boolean = false, val loads: Boolean = false, val vertical: Boolean = false)

data class CardContent(val headline: String, val date: String?, val figures: List<ShareFigure>, val names: List<String>)

private const val NAMES_ON_A_CARD = 5

/** What goes on the card: exercise names, weights and volumes only when the user turned them on. */
fun cardOf(source: ShareSource, options: ShareOptions): CardContent = CardContent(
    headline = source.headline,
    date = source.date.takeIf { options.dates },
    figures = source.figures.filter { options.loads || !it.load }.take(4),
    names = if (options.names) source.names.take(NAMES_ON_A_CARD) else emptyList()
)
