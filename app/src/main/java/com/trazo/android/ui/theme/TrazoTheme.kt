package com.trazo.android.ui.theme

import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import com.trazo.android.R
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
    /** What is written on a [PrimaryButton] fill. */
    val OnPrimary: Color,
    val SecondaryButton: Color,
    val SecondaryButtonBorder: Color,
    val SecondaryButtonText: Color,
    val Error: Color,
    val Ok: Color,
    val WarningBackground: Color,
    val WarningBorder: Color,
    val WarningText: Color
)

/**
 * The brand (brand/README.md): the navy of the icon as the ground, the blue of the "T" for what can be pressed and the teal of the
 * stroke for what TRAZO decides. The default look.
 */
internal val TrazoDarkColors = TrazoColors(
    isDark = true,
    Background = Color(0xFF080D18),
    Card = Color(0xFF111A2C),
    Sidebar = Color(0xFF0C1322),
    Border = Color(0xFF223049),
    InputBorder = Color(0xFF5C7391),
    Focus = Color(0xFF6FA8FF),
    Text = Color(0xFFF2F6FF),
    TextSecondary = Color(0xFFA9B7CF),
    Muted = Color(0xFF7E8DA8),
    Eyebrow = Color(0xFF8FB0E8),
    Link = Color(0xFF8FB0E8),
    Accent = Color(0xFF00D4B4),
    PrimaryButton = Color(0xFF3D8BFF),
    PrimaryButtonBorder = Color(0xFF6FA8FF),
    OnPrimary = Color(0xFF061027),
    SecondaryButton = Color(0xFF1A2842),
    SecondaryButtonBorder = Color(0xFF34496E),
    SecondaryButtonText = Color(0xFFE6EEF8),
    Error = Color(0xFFF0A3A3),
    Ok = Color(0xFF7FD3A0),
    WarningBackground = Color(0xFF2A2412),
    WarningBorder = Color(0xFF6B5A2E),
    WarningText = Color(0xFFE6D39B)
)

/** The same identity on a light ground, with the brand navy as the ink and accents dark enough to be read on it. */
internal val TrazoLightColors = TrazoColors(
    isDark = false,
    Background = Color(0xFFF2F5FB),
    Card = Color(0xFFFFFFFF),
    Sidebar = Color(0xFFFFFFFF),
    Border = Color(0xFFDAE3F1),
    InputBorder = Color(0xFF7C8A9E),
    Focus = Color(0xFF0B6BFF),
    Text = Color(0xFF0B1F44),
    TextSecondary = Color(0xFF41527A),
    Muted = Color(0xFF596988),
    Eyebrow = Color(0xFF36508A),
    Link = Color(0xFF0A55C9),
    Accent = Color(0xFF00705F),
    PrimaryButton = Color(0xFF0B66F5),
    PrimaryButtonBorder = Color(0xFF0A55C9),
    OnPrimary = Color(0xFFFFFFFF),
    SecondaryButton = Color(0xFFE6EEF8),
    SecondaryButtonBorder = Color(0xFFB7C7E2),
    SecondaryButtonText = Color(0xFF0B1F44),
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
    primaryContainer = Color(0xFF17386B),
    onPrimaryContainer = TrazoDarkColors.SecondaryButtonText,
    inversePrimary = TrazoDarkColors.PrimaryButton,
    secondary = TrazoDarkColors.SecondaryButton,
    onSecondary = TrazoDarkColors.SecondaryButtonText,
    secondaryContainer = Color(0xFF223A63),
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
    surfaceBright = Color(0xFF223456),
    surfaceContainerLowest = TrazoDarkColors.Background,
    surfaceContainerLow = TrazoDarkColors.Sidebar,
    surfaceContainer = Color(0xFF142036),
    surfaceContainerHigh = Color(0xFF142036),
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
    primaryContainer = Color(0xFFD9E7FF),
    onPrimaryContainer = Color(0xFF0B1F44),
    inversePrimary = TrazoDarkColors.Link,
    secondary = TrazoLightColors.SecondaryButton,
    onSecondary = TrazoLightColors.SecondaryButtonText,
    secondaryContainer = Color(0xFFDCE7FA),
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
                small = RoundedCornerShape(10.dp),
                medium = RoundedCornerShape(14.dp),
                large = RoundedCornerShape(20.dp)
            ),
            typography = TrazoType,
            content = content
        )
    }
}

/** The typeface of the wordmark (Manrope, SIL OFL; one variable file). Scripts it lacks fall back to the system font. */
@OptIn(ExperimentalTextApi::class)
val Manrope = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { weight ->
        Font(R.font.manrope, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    }
)

/** Manrope with tabular figures everywhere: figures and titles are heavy and tight, text is plain. */
private val TrazoType = Typography().run {
    fun TextStyle.brand(weight: FontWeight, spacing: Float = 0f) =
        copy(fontFamily = Manrope, fontWeight = weight, letterSpacing = spacing.sp, fontFeatureSettings = "tnum")
    Typography(
        displayLarge = displayLarge.brand(FontWeight.ExtraBold, -1f), displayMedium = displayMedium.brand(FontWeight.ExtraBold, -0.8f),
        displaySmall = displaySmall.brand(FontWeight.ExtraBold, -0.6f),
        headlineLarge = headlineLarge.brand(FontWeight.ExtraBold, -0.6f), headlineMedium = headlineMedium.brand(FontWeight.ExtraBold, -0.5f),
        headlineSmall = headlineSmall.brand(FontWeight.ExtraBold, -0.3f),
        titleLarge = titleLarge.brand(FontWeight.Bold, -0.2f), titleMedium = titleMedium.brand(FontWeight.Bold),
        titleSmall = titleSmall.brand(FontWeight.Bold),
        bodyLarge = bodyLarge.brand(FontWeight.Medium), bodyMedium = bodyMedium.brand(FontWeight.Medium), bodySmall = bodySmall.brand(FontWeight.Medium),
        labelLarge = labelLarge.brand(FontWeight.Bold), labelMedium = labelMedium.brand(FontWeight.SemiBold),
        labelSmall = labelSmall.brand(FontWeight.SemiBold)
    )
}

/** Small uppercase label with wide tracking, shown above titles (the "eyebrow" of the web app). */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        color = TrazoPalette.Eyebrow,
        style = TextStyle(fontFamily = Manrope, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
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
    shape = RoundedCornerShape(12.dp),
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
    val text = if (secondary) TrazoPalette.SecondaryButtonText else TrazoPalette.OnPrimary
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = text,
            // Disabled is a quiet surface, legible in both looks, rather than a faded blue.
            disabledContainerColor = TrazoPalette.SecondaryButton.copy(alpha = 0.6f),
            disabledContentColor = TrazoPalette.Muted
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
    // No inner margin: a link starts where the text around it starts.
    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
    colors = ButtonDefaults.textButtonColors(
        contentColor = TrazoPalette.Link,
        disabledContentColor = TrazoPalette.Muted
    ),
    content = content
)
