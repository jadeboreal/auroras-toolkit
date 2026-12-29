package dev.aurora.toolkit.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.os.Build
import android.view.RoundedCorner
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import dev.aurora.toolkit.core.GalaxyFonts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil.compose.AsyncImage
import dev.aurora.toolkit.data.AppFont
import dev.aurora.toolkit.data.AppSettings
import dev.aurora.toolkit.data.ThemeName
import dev.aurora.toolkit.data.DEFAULT_ROUNDNESS
import java.time.LocalDate

data class Palette(
    val primary: Color,
    val hover: Color,
    val button: Color,
    val link: Color,
    val glow: Color,
    val onButton: Color = Color.White
)

object Base {
    val background = Color(0xFF1A1B26)
    val text = Color(0xFFECEFF4)
    val muted = Color(0xFFB4BCCB)
    val border = Color(0x26FFFFFF)
    val field = Color(0x14FFFFFF)
    val danger = Color(0xB3B3402F)
    val error = Color(0xFFFFB4A9)
}

fun paletteFor(theme: ThemeName): Palette = when (theme) {
    ThemeName.AUTOMATIC -> Palette(
        Color(0xFF142C22), Color(0xFF254737), Color(0xFF24583E), Color(0xFF91EAB5), Color(0xFF64CF92)
    )
    ThemeName.AURORA -> Palette(
        Color(0xFF172234), Color(0xFF27354C), Color(0xFF244A45), Color(0xFFA6F5DE), Color(0xFFC4B5FD)
    )
    ThemeName.HALLOWEEN -> Palette(
        Color(0xFF302137), Color(0xFF433052), Color(0xFF633E31), Color(0xFFFFC18B), Color(0xFF9858C2)
    )
    ThemeName.CHRISTMAS -> Palette(
        Color(0xFF18332C), Color(0xFF28493E), Color(0xFF2C5543), Color(0xFFA7E4C2), Color(0xFFCA6874)
    )
    ThemeName.METRO -> Palette(
        Color(0xFF171717), Color(0xFF1766AA), Color(0xFF125DA3), Color(0xFF75BFFF), Color(0xFF0078D4)
    )
    ThemeName.HOLO -> Palette(
        Color(0xFF242424), Color(0xFF234653), Color(0xFF333333), Color(0xFF33B5E5), Color(0xFF0099CC)
    )
    ThemeName.MATERIAL_EXPRESSIVE -> Palette(
        Color(0x669C27B0), Color(0x88E91E63), Color(0x999C27B0), Color(0xFFFF80AB), Color(0x669C27B0)
    )
}

val LocalPalette = staticCompositionLocalOf { paletteFor(ThemeName.AURORA) }
private val LocalCorners = staticCompositionLocalOf { Corners(DEFAULT_ROUNDNESS.dp) }
internal val LocalDeviceCorners = staticCompositionLocalOf<Corners?> { null }
val LocalCardOpacity = staticCompositionLocalOf { 0.78f }
val LocalInterfaceMotion = staticCompositionLocalOf { true }
val LocalThemeName = staticCompositionLocalOf { ThemeName.AURORA }

@Composable
fun shape(scale: Float = 1f): AbsoluteRoundedCornerShape = LocalCorners.current.shape(scale)

internal data class Corners(
    val topLeft: Dp,
    val topRight: Dp = topLeft,
    val bottomRight: Dp = topLeft,
    val bottomLeft: Dp = topLeft
) {
    fun shape(scale: Float = 1f) = AbsoluteRoundedCornerShape(
        topLeft = CornerSize(topLeft * scale),
        topRight = CornerSize(topRight * scale),
        bottomRight = CornerSize(bottomRight * scale),
        bottomLeft = CornerSize(bottomLeft * scale)
    )
}

@Composable
private fun deviceCorners(): Corners? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val displayId = LocalView.current.display?.displayId
    return remember(context, configuration, density, displayId) {
        val manager = context.getSystemService(WindowManager::class.java) ?: return@remember null
        val insets = manager.maximumWindowMetrics.windowInsets
        fun radius(position: Int): Dp = with(density) {
            (insets.getRoundedCorner(position)?.radius ?: 0).toDp()
        }
        Corners(
            topLeft = radius(RoundedCorner.POSITION_TOP_LEFT),
            topRight = radius(RoundedCorner.POSITION_TOP_RIGHT),
            bottomRight = radius(RoundedCorner.POSITION_BOTTOM_RIGHT),
            bottomLeft = radius(RoundedCorner.POSITION_BOTTOM_LEFT)
        )
    }
}

@Composable
private fun seasonalDate(): LocalDate {
    val context = LocalContext.current
    var date by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { date = LocalDate.now() }
    DisposableEffect(context) {
        val changes = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                date = LocalDate.now()
            }
        }
        ContextCompat.registerReceiver(context, receiver, changes, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return date
}

@Composable
fun ToolkitTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val theme = if (settings.theme == ThemeName.AUTOMATIC) settings.theme.resolve(seasonalDate()) else settings.theme
    val staticPalette = remember(theme) { paletteFor(theme) }
    val screenCorners = deviceCorners()
    val corners = when {
        theme.usesSquareCorners -> Corners(0.dp)
        settings.matchDeviceRoundness && screenCorners != null -> screenCorners
        theme == ThemeName.MATERIAL_EXPRESSIVE -> Corners(28.dp)
        else -> Corners(settings.roundness.dp)
    }
    val galaxyFont by produceState<android.graphics.Typeface?>(null, context, settings.galaxyAppFont) {
        value = settings.galaxyAppFont?.let { packageName ->
            withContext(Dispatchers.IO) { GalaxyFonts.typeface(context, packageName) }
        }
    }
    val family = galaxyFont?.let { FontFamily(it) } ?: when (settings.appFont) {
        AppFont.DEFAULT -> null
        AppFont.SANS -> FontFamily.SansSerif
        AppFont.CONDENSED -> androidx.compose.runtime.remember {
            FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
        }
        AppFont.SERIF -> FontFamily.Serif
        AppFont.MONOSPACE -> FontFamily.Monospace
    }
    val typography = remember(family, settings.boldText, theme) {
        val defaultFamily = family ?: FontFamily.SansSerif.takeIf { theme.usesSquareCorners }
        fun styled(style: TextStyle, metroHeading: Boolean = false) = style.copy(
            fontFamily = defaultFamily ?: style.fontFamily,
            fontWeight = when {
                settings.boldText -> FontWeight.Bold
                metroHeading && theme == ThemeName.METRO -> FontWeight.Light
                else -> style.fontWeight
            }
        )
        val base = Typography()
        val smallDisplay = if (theme == ThemeName.METRO) {
            base.displaySmall.copy(fontSize = 40.sp, lineHeight = 46.sp)
        } else base.displaySmall
        base.copy(
            displayLarge = styled(base.displayLarge, true),
            displayMedium = styled(base.displayMedium, true),
            displaySmall = styled(smallDisplay, true),
            headlineLarge = styled(base.headlineLarge, true),
            headlineMedium = styled(base.headlineMedium, true),
            headlineSmall = styled(base.headlineSmall, true),
            titleLarge = styled(base.titleLarge),
            titleMedium = styled(base.titleMedium),
            titleSmall = styled(base.titleSmall),
            bodyLarge = styled(base.bodyLarge),
            bodyMedium = styled(base.bodyMedium),
            bodySmall = styled(base.bodySmall),
            labelLarge = styled(base.labelLarge),
            labelMedium = styled(base.labelMedium),
            labelSmall = styled(base.labelSmall)
        )
    }
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val themeColors = remember(context, configuration, theme) {
        when (theme) {
            ThemeName.AURORA -> darkColorScheme(
                primary = staticPalette.link,
                onPrimary = Color(0xFF0D2A23),
                primaryContainer = staticPalette.button,
                onPrimaryContainer = Color(0xFFD1F9EC),
                secondary = Color(0xFFB6A7FF),
                onSecondary = Color(0xFF231948),
                background = Color(0xFF0D1421),
                onBackground = Color(0xFFF0F3FC),
                surface = Color(0xFF161F30),
                onSurface = Color(0xFFF0F3FC),
                surfaceVariant = staticPalette.primary,
                onSurfaceVariant = Color(0xFFD9E2F5),
                outline = Color(0xFF536484)
            )
            ThemeName.MATERIAL_EXPRESSIVE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    dynamicDarkColorScheme(context)
                } else {
                    darkColorScheme(
                        primary = Color(0xFFFF80AB),
                        onPrimary = Color(0xFF510023),
                        primaryContainer = Color(0xFF7B1FA2),
                        onPrimaryContainer = Color(0xFFF3E5F5),
                        secondary = Color(0xFFEA80FC),
                        onSecondary = Color(0xFF4A0072),
                        secondaryContainer = Color(0xFF8E24AA),
                        onSecondaryContainer = Color(0xFFFCE4EC),
                        tertiary = Color(0xFF80D8FF),
                        onTertiary = Color(0xFF00363A),
                        background = Color(0xFF0D0814),
                        onBackground = Color(0xFFF5EBF8),
                        surface = Color(0xFF15101E),
                        onSurface = Color(0xFFF5EBF8),
                        surfaceVariant = Color(0xFF4A3B5C),
                        onSurfaceVariant = Color(0xFFD8B4FE),
                        outline = Color(0xFFBA68C8),
                        error = Color(0xFFFFB4A9)
                    )
                }
            }
            else -> darkColorScheme(
                primary = staticPalette.link,
                onPrimary = Color.Black,
                secondary = staticPalette.link,
                background = when (theme) {
                    ThemeName.AUTOMATIC -> Color(0xFF0D2117)
                    ThemeName.METRO -> Color(0xFF080808)
                    ThemeName.HOLO -> Color(0xFF101010)
                    ThemeName.HALLOWEEN -> Color(0xFF16101A)
                    ThemeName.CHRISTMAS -> Color(0xFF0D201A)
                    else -> Color(0xFF0F1218)
                },
                onBackground = Base.text,
                surface = when (theme) {
                    ThemeName.AUTOMATIC, ThemeName.METRO, ThemeName.HOLO, ThemeName.HALLOWEEN, ThemeName.CHRISTMAS -> staticPalette.primary
                    else -> Color(0xFF141820)
                },
                onSurface = Base.text,
                surfaceVariant = if (theme.usesSquareCorners || theme == ThemeName.AUTOMATIC) staticPalette.primary else Color(0xFF222736),
                onSurfaceVariant = Base.muted,
                outline = Color(0x40FFFFFF)
            )
        }
    }
    val customAccent = settings.accentColor?.takeIf { settings.theme.supportsCustomAccent }
    val accent = remember(customAccent, theme, themeColors, settings.oldAccentColors) {
        customAccent?.let {
            val surface = if (settings.oldAccentColors && theme == ThemeName.METRO) Color(0xFF222736)
                else themeColors.surfaceVariant
            AccentTones(accentSwatch(it), surface, settings.oldAccentColors)
        }
    }
    val colors = remember(themeColors, accent) {
        accent?.let {
            themeColors.copy(
                primary = it.foreground,
                onPrimary = Color.Black,
                primaryContainer = it.container,
                onPrimaryContainer = it.onContainer,
                secondary = it.foreground,
                onSecondary = Color.Black,
                secondaryContainer = it.container,
                onSecondaryContainer = it.onContainer,
                surfaceTint = it.foreground
            )
        } ?: themeColors
    }
    val palette = remember(themeColors, staticPalette, theme, accent) {
        val default = if (theme == ThemeName.MATERIAL_EXPRESSIVE) {
            Palette(
                primary = themeColors.primaryContainer.copy(alpha = 0.45f),
                hover = themeColors.primary.copy(alpha = 0.5f),
                button = themeColors.primaryContainer,
                link = themeColors.primary,
                glow = themeColors.primary.copy(alpha = 0.35f)
            )
        } else staticPalette
        accent?.let { default.copy(button = it.container, link = it.foreground, onButton = it.onContainer) } ?: default
    }
    val shapes = remember(corners) {
        val regular = corners.shape()
        Shapes(extraSmall = corners.shape(0.5f), small = regular, medium = regular, large = regular, extraLarge = regular)
    }
    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalCorners provides corners,
        LocalDeviceCorners provides screenCorners,
        LocalCardOpacity provides settings.cardOpacity,
        LocalContentColor provides Base.text,
        LocalThemeName provides theme,
        LocalInterfaceMotion provides settings.animations
    ) {
        MaterialTheme(colorScheme = colors, typography = typography, shapes = shapes, content = content)
    }
}

internal fun accentSwatch(hex: String): Color = Color(hex.removePrefix("#").toInt(16) or 0xFF000000.toInt())

internal class AccentTones(seed: Color, surface: Color, oldStyle: Boolean) {
    val foreground = (0..20).asSequence()
        .map { lerp(seed, Color.White, it / 20f) }
        .firstOrNull { (it.luminance() + 0.05f) / (surface.luminance() + 0.05f) >= 4.5f }
        ?: Color.White
    val container = if (oldStyle) lerp(seed, Color.Black, 0.67f) else seed
    val onContainer = if (oldStyle) Color.White else readableAccentContent(container)
}

internal fun readableAccentContent(background: Color): Color =
    if (background.luminance() >= 0.179f) Color.Black else Color.White

@Composable
fun AppBackground(settings: AppSettings, content: @Composable BoxScope.() -> Unit) {
    val selectedWallpaper = remember(settings.wallpaperUri) { wallpaperModel(settings.wallpaperUri) }
    val theme = LocalThemeName.current
    val defaultWallpaper = when (theme) {
        ThemeName.AURORA -> true
        else -> false
    }
    val wallpaper = selectedWallpaper ?: dev.aurora.toolkit.R.drawable.background.takeIf { defaultWallpaper }
    val background = MaterialTheme.colorScheme.background
    val palette = LocalPalette.current
    val backdrop = remember(theme, background, palette) {
        when (theme) {
            ThemeName.AUTOMATIC, ThemeName.HALLOWEEN, ThemeName.CHRISTMAS ->
                Brush.verticalGradient(listOf(palette.primary, background, palette.glow.copy(alpha = 0.18f)))
            ThemeName.AURORA ->
                Brush.verticalGradient(listOf(Color(0xFF222842), background, Color(0xFF111C26)))
            else -> null
        }
    }
    val modifier = if (wallpaper == null && backdrop != null) Modifier.background(background).background(backdrop)
        else Modifier.background(background)
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().then(modifier).onSizeChanged { viewport = it }) {
        if (wallpaper != null) {
            val blur = settings.wallpaperBlur.dp
            val dim = settings.wallpaperDim
            AsyncImage(
                model = wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(blur)
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
        }
        val texture = rememberFrostTexture(wallpaper, viewport, background, settings.wallpaperBlur)
        val cardTexture = rememberFrostTexture(wallpaper, viewport, background, settings.wallpaperBlur, surfaceBlur = 6f)
        CompositionLocalProvider(LocalWallpaperScene provides WallpaperScene(texture, cardTexture, viewport, background, settings.wallpaperDim, backdrop)) {
            content()
        }
    }
}
