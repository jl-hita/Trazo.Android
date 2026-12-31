package com.trazo.android.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The colours of one look of the app. Both looks have the same roles, so a screen never asks which one it is in. */
class TrazoColors(
    val isDark: Boolean,
    val Background: Color,
    val Card: Color,
    val Sidebar: Color,
    val Border: Color,
    val InputBorder: Color,
    val Focus: Color,
    val Text: Color,
    val TextSecondary: Color,
    val Muted: Color,
    val Eyebrow: Color,
    val Link: Color,
    /** The teal of the logo, used only for what TRAZO decides: the load and the warm-up it proposes, and the brand line. */
    val Accent: Color,
    val PrimaryButton: Color,
    val PrimaryButtonBorder: Color,
    val SecondaryButton: Color,
    val SecondaryButtonBorder: Color,
    val SecondaryButtonText: Color,
    val Error: Color,
    val Ok: Color,
    val WarningBackground: Color,
    val WarningBorder: Color,
    val WarningText: Color
)

/** Palette taken from the TRAZO administration web app, so both clients look the same. The default look. */
internal val TrazoDarkColors = TrazoColors(
    isDark = true,
    Background = Color(0xFF0D1119),
    Card = Color(0xFF131B27),
    Sidebar = Color(0xFF111722),
    Border = Color(0xFF293444),
    InputBorder = Color(0xFF5C7391),
    Focus = Color(0xFF6D8EB5),
    Text = Color(0xFFE8EDF5),
    TextSecondary = Color(0xFFAAB6C7),
    Muted = Color(0xFF7F8DA0),
    Eyebrow = Color(0xFF8291A6),
    Link = Color(0xFF8FB0D6),
    Accent = Color(0xFF00D4B4),
    PrimaryButton = Color(0xFF3B6EA8),
    PrimaryButtonBorder = Color(0xFF6D9BD2),
    SecondaryButton = Color(0xFF1B2A3E),
    SecondaryButtonBorder = Color(0xFF4A6585),
    SecondaryButtonText = Color(0xFFE4EDF8),
    Error = Color(0xFFF0A3A3),
    Ok = Color(0xFF7FD3A0),
    WarningBackground = Color(0xFF2A2412),
    WarningBorder = Color(0xFF6B5A2E),
    WarningText = Color(0xFFE6D39B)
)

/** The same identity on an off-white background: the same blue, with accents dark enough to be read on it. */
internal val TrazoLightColors = TrazoColors(
    isDark = false,
    Background = Color(0xFFF4F6F9),
    Card = Color(0xFFFFFFFF),
    Sidebar = Color(0xFFFFFFFF),
    Border = Color(0xFFD5DEE9),
    InputBorder = Color(0xFF7C8A9E),
    Focus = Color(0xFF2A5C93),
    Text = Color(0xFF101826),
    TextSecondary = Color(0xFF445268),
    Muted = Color(0xFF5B6A80),
    Eyebrow = Color(0xFF56657B),
    Link = Color(0xFF2A5C93),
    Accent = Color(0xFF00705F),
    PrimaryButton = Color(0xFF3B6EA8),
    PrimaryButtonBorder = Color(0xFF2F5A8A),
    SecondaryButton = Color(0xFFE8EEF6),
    SecondaryButtonBorder = Color(0xFFAFC0D6),
    SecondaryButtonText = Color(0xFF1B2A3E),
    Error = Color(0xFFB3261E),
    Ok = Color(0xFF17703F),
    WarningBackground = Color(0xFFFFF6DA),
    WarningBorder = Color(0xFFE0C170),
    WarningText = Color(0xFF6A4E00)
)

private val LocalTrazoColors = staticCompositionLocalOf { TrazoDarkColors }

/** The colours of the look in use, set by [TrazoTheme]. */
val TrazoPalette: TrazoColors
    @Composable @ReadOnlyComposable get() = LocalTrazoColors.current

/**
 * Every role is set: any left out would take Material's own greys and purples (dialogs, menus, sliders, switches).
 * `primary` is the light blue because Material writes text with it (text and outlined buttons, focused fields) on dark
 * surfaces; the darker [TrazoColors.PrimaryButton] is the fill of the app's own buttons.
 */
internal val TrazoDarkScheme = darkColorScheme(
    primary = TrazoDarkColors.Link,
    onPrimary = TrazoDarkColors.Background,
    primaryContainer = Color(0xFF25456B),
    onPrimaryContainer = TrazoDarkColors.SecondaryButtonText,
    inversePrimary = TrazoDarkColors.PrimaryButton,
    secondary = TrazoDarkColors.SecondaryButton,
    onSecondary = TrazoDarkColors.SecondaryButtonText,
    secondaryContainer = Color(0xFF2A3D57),
    onSecondaryContainer = TrazoDarkColors.SecondaryButtonText,
    tertiary = TrazoDarkColors.Ok,
    onTertiary = TrazoDarkColors.Background,
    tertiaryContainer = Color(0xFF1D4432),
    onTertiaryContainer = Color(0xFFD3F3E0),
    background = TrazoDarkColors.Background,
    onBackground = TrazoDarkColors.Text,
    surface = TrazoDarkColors.Card,
    onSurface = TrazoDarkColors.Text,
    surfaceVariant = TrazoDarkColors.SecondaryButton,
    onSurfaceVariant = TrazoDarkColors.TextSecondary,
    surfaceTint = TrazoDarkColors.Link,
    surfaceDim = TrazoDarkColors.Background,
    surfaceBright = Color(0xFF223249),
    surfaceContainerLowest = TrazoDarkColors.Background,
    surfaceContainerLow = TrazoDarkColors.Sidebar,
    surfaceContainer = Color(0xFF162030),
    surfaceContainerHigh = Color(0xFF172131),
    surfaceContainerHighest = TrazoDarkColors.SecondaryButton,
    inverseSurface = TrazoDarkColors.Text,
    inverseOnSurface = TrazoDarkColors.Background,
    // Also the thumb and border of an unchecked switch, so it has to stand out from the surfaces.
    outline = TrazoDarkColors.Muted,
    outlineVariant = TrazoDarkColors.Border,
    error = TrazoDarkColors.Error,
    onError = TrazoDarkColors.Background,
    errorContainer = Color(0xFF4A2224),
    onErrorContainer = Color(0xFFFFDADA)
)

/** The light counterpart: here `primary` is the dark blue, again the one that can be read as text. */
internal val TrazoLightScheme = lightColorScheme(
    primary = TrazoLightColors.Link,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4F7),
    onPrimaryContainer = Color(0xFF10325C),
    inversePrimary = TrazoDarkColors.Link,
    secondary = TrazoLightColors.SecondaryButton,
    onSecondary = TrazoLightColors.SecondaryButtonText,
    secondaryContainer = Color(0xFFD6E2F2),
    onSecondaryContainer = TrazoLightColors.SecondaryButtonText,
    tertiary = TrazoLightColors.Ok,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD3F0DE),
    onTertiaryContainer = Color(0xFF0B3D22),
    background = TrazoLightColors.Background,
    onBackground = TrazoLightColors.Text,
    surface = TrazoLightColors.Card,
    onSurface = TrazoLightColors.Text,
    surfaceVariant = TrazoLightColors.SecondaryButton,
    onSurfaceVariant = TrazoLightColors.TextSecondary,
    surfaceTint = TrazoLightColors.Link,
    surfaceDim = Color(0xFFE4E9F0),
    surfaceBright = TrazoLightColors.Card,
    surfaceContainerLowest = TrazoLightColors.Card,
    surfaceContainerLow = TrazoLightColors.Sidebar,
    surfaceContainer = TrazoLightColors.Card,
    surfaceContainerHigh = TrazoLightColors.Card,
    surfaceContainerHighest = TrazoLightColors.SecondaryButton,
    inverseSurface = Color(0xFF1B2533),
    inverseOnSurface = TrazoLightColors.Background,
    outline = TrazoLightColors.Muted,
    outlineVariant = TrazoLightColors.Border,
    error = TrazoLightColors.Error,
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF5C1410)
)

@Composable
fun TrazoTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTrazoColors provides if (dark) TrazoDarkColors else TrazoLightColors) {
        MaterialTheme(
            colorScheme = if (dark) TrazoDarkScheme else TrazoLightScheme,
            shapes = Shapes(
                small = RoundedCornerShape(6.dp),
                medium = RoundedCornerShape(8.dp),
                large = RoundedCornerShape(10.dp)
            ),
            typography = TrazoType,
            content = content
        )
    }
}

/** The system font with tabular figures everywhere; titles and figures carry more weight than text. */
private val TrazoType = Typography().run {
    fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")
    fun TextStyle.strong() = copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold)
    Typography(
        displayLarge = displayLarge.strong(), displayMedium = displayMedium.strong(), displaySmall = displaySmall.strong(),
        headlineLarge = headlineLarge.strong(), headlineMedium = headlineMedium.strong(), headlineSmall = headlineSmall.strong(),
        titleLarge = titleLarge.strong(), titleMedium = titleMedium.strong(), titleSmall = titleSmall.strong(),
        bodyLarge = bodyLarge.tabular(), bodyMedium = bodyMedium.tabular(), bodySmall = bodySmall.tabular(),
        labelLarge = labelLarge.tabular(), labelMedium = labelMedium.tabular(), labelSmall = labelSmall.tabular()
    )
}

/** Small uppercase label with wide tracking, shown above titles (the "eyebrow" of the web app). */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        color = TrazoPalette.Eyebrow,
        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
    )
}

@Composable
fun TrazoField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    minLines: Int = 1,
    isError: Boolean = false,
    placeholder: String? = null,
    trailingIcon: @Composable (() -> Unit)? = null
) = OutlinedTextField(
    value = value,
    trailingIcon = trailingIcon,
    isError = isError,
    placeholder = placeholder?.let { text -> { Text(text, color = TrazoPalette.Muted) } },
    onValueChange = onValueChange,
    modifier = modifier,
    label = label,
    keyboardOptions = keyboardOptions,
    visualTransformation = visualTransformation,
    singleLine = singleLine,
    minLines = if (singleLine) 1 else minLines,
    maxLines = if (singleLine) 1 else 6,
    shape = RoundedCornerShape(6.dp),
    colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = TrazoPalette.Focus,
        unfocusedBorderColor = TrazoPalette.InputBorder,
        focusedContainerColor = TrazoPalette.Background,
        unfocusedContainerColor = TrazoPalette.Background,
        focusedTextColor = TrazoPalette.Text,
        unfocusedTextColor = TrazoPalette.Text,
        focusedLabelColor = TrazoPalette.TextSecondary,
        unfocusedLabelColor = TrazoPalette.TextSecondary,
        cursorColor = TrazoPalette.Link
    )
)

@Composable
fun TrazoButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    secondary: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val container = if (secondary) TrazoPalette.SecondaryButton else TrazoPalette.PrimaryButton
    val border = if (secondary) TrazoPalette.SecondaryButtonBorder else TrazoPalette.PrimaryButtonBorder
    val text = if (secondary) TrazoPalette.SecondaryButtonText else Color.White
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, if (enabled) border else border.copy(alpha = 0.45f)),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = text,
            disabledContainerColor = container.copy(alpha = 0.45f),
            disabledContentColor = text.copy(alpha = 0.6f)
        ),
        content = content
    )
}

@Composable
fun TrazoLink(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) = TextButton(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    colors = ButtonDefaults.textButtonColors(
        contentColor = TrazoPalette.Link,
        disabledContentColor = TrazoPalette.Muted
    ),
    content = content
)
