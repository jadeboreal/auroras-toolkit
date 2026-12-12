package dev.aurora.toolkit.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.aurora.toolkit.R
import dev.aurora.toolkit.ToolkitViewModel
import dev.aurora.toolkit.data.AppSettings
import dev.aurora.toolkit.data.Keys
import kotlin.math.roundToInt

private enum class Wallpaper(val label: String, val drawable: Int) {
    ARCHITECTURE("Architecture", R.drawable.wallpaper_architecture),
    BUBBLEGUM("Bubblegum", R.drawable.wallpaper_bubblegum),
    CANYON("Canyon", R.drawable.wallpaper_canyon),
    CHROMA("Chroma", R.drawable.wallpaper_chroma),
    ESCAPE("Escape", R.drawable.wallpaper_escape),
    FIBER("Fiber", R.drawable.wallpaper_fiber),
    FIDELITY("Fidelity", R.drawable.wallpaper_fidelity),
    FLORA("Flora", R.drawable.wallpaper_flora),
    KEPLER("Kepler", R.drawable.wallpaper_kepler),
    LEAF("Leaf", R.drawable.wallpaper_leaf),
    NOIR("Noir", R.drawable.wallpaper_noir),
    OUT_OF_THE_BOX("Out of the Box", R.drawable.wallpaper_outofthebox);

    val key: String get() = "preset:$name"
}

internal fun wallpaperModel(selection: String?): Any? =
    Wallpaper.entries.firstOrNull { it.key == selection }?.drawable
        ?: selection?.takeIf { !it.startsWith("preset:") }?.let(Uri::parse)

@Composable
internal fun WallpaperSettings(vm: ToolkitViewModel, settings: AppSettings) {
    val context = LocalContext.current
    var error by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            error = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                vm.set(Keys.WALLPAPER, uri.toString())
            }.isFailure
        }
    }

    GlassCard(title = "App wallpaper") {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Wallpaper.entries.forEach { wallpaper ->
                val selected = wallpaper.key == settings.wallpaperUri
                Column(
                    Modifier.semantics { this.selected = selected }
                        .clickable(role = Role.Button) {
                            error = false
                            vm.set(Keys.WALLPAPER, wallpaper.key)
                        },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AsyncImage(
                        model = wallpaper.drawable,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 100.dp, height = 70.dp)
                            .clip(shape()).then(
                                if (selected) Modifier.border(3.dp, LocalPalette.current.link, shape())
                                else Modifier
                            )
                    )
                    Text(wallpaper.label, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SiteButton("Choose image", { picker.launch(arrayOf("image/*")) })
            SiteButton("Reset", { error = false; vm.clearWallpaper() }, enabled = settings.wallpaperUri != null)
        }
        if (error) Text("Could not keep access to that image. Try choosing a local file.", color = Base.error)

        SliderSetting("Dim wallpaper", "${(settings.wallpaperDim * 100).roundToInt()}%", settings.wallpaperDim, 0f..0.85f) {
            vm.set(Keys.WALLPAPER_DIM, it)
        }
        SliderSetting("Blur wallpaper", "${settings.wallpaperBlur.roundToInt()} dp", settings.wallpaperBlur, 0f..32f) {
            vm.set(Keys.WALLPAPER_BLUR, it)
        }
    }
}
