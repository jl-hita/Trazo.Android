package com.trazo.android.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.trazo.android.ui.theme.TrazoColorScheme
import com.trazo.android.ui.theme.TrazoPalette
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG contrast of the colour pairs the screens (and Material's defaults) put together. */
class ThemeContrastTest {
    private val scheme = TrazoColorScheme

    /** Where content is drawn: screens, cards, bars, dialogs, menus and date pickers. */
    private val surfaces = listOf(
        scheme.background, scheme.surface, scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh
    )

    private fun ratio(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun assertRatio(minimum: Float, foreground: Color, background: Color) =
        assertTrue("$foreground on $background is ${ratio(foreground, background)}, under $minimum", ratio(foreground, background) >= minimum)

    @Test fun textIsReadableOnEverySurface() {
        val texts = listOf(
            scheme.primary, scheme.onSurface, scheme.onSurfaceVariant, scheme.error,
            TrazoPalette.Link, TrazoPalette.Muted, TrazoPalette.Ok
        )
        for (surface in surfaces) for (text in texts) assertRatio(4.5f, text, surface)
    }

    @Test fun textIsReadableOnItsContainer() {
        listOf(
            scheme.onPrimary to scheme.primary,
            scheme.onPrimaryContainer to scheme.primaryContainer,
            scheme.onSecondary to scheme.secondary,
            scheme.onSecondaryContainer to scheme.secondaryContainer,
            scheme.onTertiary to scheme.tertiary,
            scheme.onTertiaryContainer to scheme.tertiaryContainer,
            scheme.onError to scheme.error,
            scheme.onErrorContainer to scheme.errorContainer,
            scheme.inverseOnSurface to scheme.inverseSurface,
            Color.White to TrazoPalette.PrimaryButton,
            TrazoPalette.SecondaryButtonText to TrazoPalette.SecondaryButton,
            TrazoPalette.WarningText to TrazoPalette.WarningBackground
        ).forEach { (text, container) -> assertRatio(4.5f, text, container) }
    }

    @Test fun controlsStandOutFromTheirBackground() {
        for (surface in surfaces) assertRatio(3f, scheme.outline, surface)
        // The unchecked switch: thumb and border over its own track.
        assertRatio(3f, scheme.outline, scheme.surfaceContainerHighest)
    }
}
