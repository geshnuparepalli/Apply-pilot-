package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.model.ThemeStyle

@Immutable
data class SemanticColors(
    val verified: Color,
    val verifiedContainer: Color,
    val warning: Color,
    val warningContainer: Color
)

val LocalSemanticColors = staticCompositionLocalOf {
    SemanticColors(
        verified = EditorialVerified,
        verifiedContainer = EditorialVerifiedContainer,
        warning = EditorialWarning,
        warningContainer = EditorialWarningContainer
    )
}

private val EditorialLightColorScheme = lightColorScheme(
    primary = EditorialPrimary,
    onPrimary = Color.White,
    primaryContainer = EditorialPrimaryContainer,
    onPrimaryContainer = EditorialOnPrimaryContainer,
    secondary = EditorialSecondary,
    onSecondary = Color.White,
    secondaryContainer = EditorialSecondaryContainer,
    onSecondaryContainer = EditorialSecondary,
    background = EditorialBackground,
    onBackground = EditorialInk,
    surface = EditorialSurface,
    onSurface = EditorialInk,
    surfaceVariant = EditorialSurfaceVariant,
    onSurfaceVariant = EditorialInkMuted,
    outline = EditorialOutline,
    outlineVariant = EditorialOutline.copy(alpha = 0.6f),
    error = EditorialError,
    onError = Color.White,
    errorContainer = EditorialErrorContainer,
    onErrorContainer = EditorialError
)

private val ExecutiveSlateDarkColorScheme = darkColorScheme(
    primary = SlatePrimary,
    onPrimary = SlateOnPrimary,
    primaryContainer = SlatePrimaryContainer,
    onPrimaryContainer = SlateOnPrimaryContainer,
    secondary = SlateSecondary,
    onSecondary = SlateOnPrimary,
    secondaryContainer = SlateSecondaryContainer,
    onSecondaryContainer = SlateOnSecondaryContainer,
    background = SlateBackground,
    onBackground = SlateText,
    surface = SlateSurface,
    onSurface = SlateText,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = SlateTextMuted,
    outline = SlateOutline,
    outlineVariant = SlateOutline.copy(alpha = 0.6f),
    error = SlateError,
    onError = SlateBackground,
    errorContainer = SlateErrorContainer,
    onErrorContainer = SlateText
)

val ApplyPilotShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ApplyPilotTheme(
    themeStyle: ThemeStyle = ThemeStyle.EDITORIAL,
    systemDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val useDark = when (themeStyle) {
        ThemeStyle.EDITORIAL -> false
        ThemeStyle.SLATE_DARK -> true
        ThemeStyle.DYNAMIC -> systemDarkTheme
    }

    val colorScheme = when (themeStyle) {
        ThemeStyle.EDITORIAL -> EditorialLightColorScheme
        ThemeStyle.SLATE_DARK -> ExecutiveSlateDarkColorScheme
        ThemeStyle.DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDarkTheme) ExecutiveSlateDarkColorScheme else EditorialLightColorScheme
            }
        }
    }

    val semanticColors = if (useDark) {
        SemanticColors(
            verified = SlateVerified,
            verifiedContainer = SlateVerifiedContainer,
            warning = SlateSecondary,
            warningContainer = SlateSecondaryContainer
        )
    } else {
        SemanticColors(
            verified = EditorialVerified,
            verifiedContainer = EditorialVerifiedContainer,
            warning = EditorialWarning,
            warningContainer = EditorialWarningContainer
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ApplyPilotTypography,
            shapes = ApplyPilotShapes,
            content = content
        )
    }
}
