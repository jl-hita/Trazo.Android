package com.trazo.android.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.trazo.android.ui.theme.TrazoDarkColors
import com.trazo.android.ui.theme.TrazoDarkScheme
import com.trazo.android.ui.theme.TrazoLightColors
import com.trazo.android.ui.theme.TrazoLightScheme
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG contrast of the colour pairs the screens (and Material's defaults) put together, in both looks. */
class ThemeContrastTest {
    private val looks = listOf(TrazoDarkColors to TrazoDarkScheme, TrazoLightColors to TrazoLightScheme)

    /** Where content is drawn: screens, cards, bars, dialogs, menus and date pickers. */
    private fun surfaces(scheme: ColorScheme) = listOf(
        scheme.background, scheme.surface, scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh
    )

    private fun ratio(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun assertRatio(minimum: Float, foreground: Color, background: Color) =
        assertTrue("$foreground on $background is ${ratio(foreground, background)}, under $minimum", ratio(foreground, background) >= minimum)

    @Test fun textIsReadableOnEverySurface() = looks.forEach { (colors, scheme) ->
        val texts = listOf(
            scheme.primary, scheme.onSurface, scheme.onSurfaceVariant, scheme.error,
            colors.Text, colors.TextSecondary, colors.Link, colors.Muted, colors.Eyebrow, colors.Ok, colors.Error
        )
        for (surface in surfaces(scheme)) for (text in texts) assertRatio(4.5f, text, surface)
    }

    @Test fun textIsReadableOnItsContainer() = looks.forEach { (colors, scheme) ->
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
            colors.OnPrimary to colors.PrimaryButton,
            colors.SecondaryButtonText to colors.SecondaryButton,
            colors.TextSecondary to colors.SecondaryButton,
            colors.Background to colors.Ok,
            colors.WarningText to colors.WarningBackground
        ).forEach { (text, container) -> assertRatio(4.5f, text, container) }
    }

    @Test fun controlsStandOutFromTheirBackground() = looks.forEach { (_, scheme) ->
        for (surface in surfaces(scheme)) assertRatio(3f, scheme.outline, surface)
        // The unchecked switch: thumb and border over its own track.
        assertRatio(3f, scheme.outline, scheme.surfaceContainerHighest)
    }
}
