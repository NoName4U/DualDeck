package app.gamenative.dualscreen

import android.content.Context
import android.os.StatFs
import android.os.storage.StorageManager
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.gamenative.PrefManager
import app.gamenative.R
import app.gamenative.ui.components.rememberCustomGameFolderPicker
import app.gamenative.ui.util.SnackbarManager
import app.gamenative.utils.CustomGameScanner
import app.gamenative.utils.StorageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** One place new games can install to. [paths] are the ones that count as this place, the first is used. */
internal data class StoragePlace(
    val kind: Kind,
    val title: String,
    val paths: List<String>,
    val free: Long?,
    val total: Long?,
) {
    enum class Kind { DEVICE, CARD, FOLDER, CHOOSE }
}

/**
 * Where new games install: the device's own storage, an SD card or USB drive (a DualDeck folder
 * on it), or any folder picked with "Choose a folder…". Games already installed stay put.
 */
internal object DualStorage {
    /** Every place to offer, in order. Reads the disks, so call it off the main thread. */
    fun places(context: Context): List<StoragePlace> {
        val out = mutableListOf<StoragePlace>()
        val device = space(context.dataDir)
        out += StoragePlace(StoragePlace.Kind.DEVICE, context.getString(R.string.dualdeck_storage_device), emptyList(), device?.first, device?.second)
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        for (dir in StorageUtils.getExternalInstallTargets(context)) {
            val root = StorageUtils.preferredInstallRoot(dir)
            val label = StorageUtils.findStorageVolume(sm, dir)?.getDescription(context)
                ?: context.getString(R.string.dualdeck_storage_card)
            val s = space(dir)
            val aliases = listOfNotNull(root, dir.absolutePath, StorageUtils.publicInstallRoot(dir)?.absolutePath).distinct()
            out += StoragePlace(StoragePlace.Kind.CARD, label, aliases, s?.first, s?.second)
        }
        val taken = out.flatMap { it.paths }.toSet()
        // Folders picked before, newest first, while they still exist.
        for (path in PrefManager.installFolders.reversed().filter { it !in taken && File(it).isDirectory }.take(MAX_FOLDERS)) {
            val s = space(File(path))
            out += StoragePlace(StoragePlace.Kind.FOLDER, File(path).name.ifEmpty { path }, listOf(path), s?.first, s?.second)
        }
        out += StoragePlace(StoragePlace.Kind.CHOOSE, context.getString(R.string.dualdeck_storage_choose), emptyList(), null, null)
        return out
    }

    /** Which of [places] new games go to now, or -1 if none of them. */
    fun currentIndex(places: List<StoragePlace>): Int {
        if (!PrefManager.useExternalStorage) return places.indexOfFirst { it.kind == StoragePlace.Kind.DEVICE }
        val path = PrefManager.externalStoragePath
        return places.indexOfFirst { it.kind != StoragePlace.Kind.CHOOSE && path in it.paths }
    }

    /** Installs new games to [place] from now on. Not for [StoragePlace.Kind.CHOOSE]. */
    fun use(place: StoragePlace) {
        when (place.kind) {
            StoragePlace.Kind.DEVICE -> PrefManager.useExternalStorage = false
            StoragePlace.Kind.CARD, StoragePlace.Kind.FOLDER -> {
                // Turning external on clears the path, so set the path after.
                PrefManager.useExternalStorage = true
                PrefManager.externalStoragePath = place.paths.first()
            }
            StoragePlace.Kind.CHOOSE -> Unit
        }
    }

    /** Installs new games to the folder at [path] from now on. False if DualDeck can't write there. */
    fun useFolder(path: String): Boolean {
        val dir = File(path)
        if (!dir.isDirectory && !dir.mkdirs()) return false
        if (!dir.canWrite()) return false
        PrefManager.installFolders = PrefManager.installFolders.filter { it != path } + path
        use(StoragePlace(StoragePlace.Kind.FOLDER, dir.name, listOf(path), null, null))
        return true
    }

    private fun space(dir: File): Pair<Long, Long>? = runCatching {
        val s = StatFs(dir.path)
        s.availableBytes to s.totalBytes
    }.getOrNull()?.takeIf { it.second > 0 }

    private const val MAX_FOLDERS = 3
}

/** The places to install to, which one is in use, and how to pick one (a folder opens Android's picker). */
internal class StorageChooser(
    val places: List<StoragePlace>,
    val current: Int,
    val choose: (Int) -> Unit,
)

@Composable
internal fun rememberStorageChooser(): StorageChooser {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val places by produceState(emptyList<StoragePlace>(), version) {
        value = withContext(Dispatchers.IO) { DualStorage.places(context.applicationContext) }
    }
    // A folder outside DualDeck's own needs all files access first: waiting for it here.
    var pending by rememberSaveable { mutableStateOf<String?>(null) }

    fun finish(path: String) {
        if (!DualStorage.useFolder(path)) {
            SnackbarManager.show(context.getString(R.string.dualdeck_storage_folder_failed))
        }
        version++
    }

    val picker = rememberCustomGameFolderPicker(
        onPathSelected = { path ->
            if (CustomGameScanner.hasStoragePermission(context, path)) {
                finish(path)
            } else {
                pending = path
                CustomGameScanner.requestManageExternalStoragePermission(context)
            }
        },
        onFailure = { SnackbarManager.show(it) },
    )

    // Back from Android's settings: finish the folder if access was given, and recheck the disks.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            val path = pending
            if (path != null && CustomGameScanner.hasStoragePermission(context, path)) {
                pending = null
                finish(path)
            } else {
                version++
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val current = remember(places, version) { DualStorage.currentIndex(places) }
    return StorageChooser(places, current) { index ->
        val place = places.getOrNull(index) ?: return@StorageChooser
        if (place.kind == StoragePlace.Kind.CHOOSE) {
            picker.launchPicker()
        } else {
            DualStorage.use(place)
            version++
        }
    }
}

/**
 * The places as a list of rows, the one in use ticked. [cursor] rings a row moved to with the
 * controller from the other screen; rows on this screen also ring when focused.
 */
@Composable
internal fun StoragePlaces(chooser: StorageChooser, modifier: Modifier = Modifier, cursor: Int? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        chooser.places.forEachIndexed { i, place ->
            StorageRow(place, selected = i == chooser.current, ringed = i == cursor) { chooser.choose(i) }
        }
    }
}

@Composable
private fun StorageRow(place: StoragePlace, selected: Boolean, ringed: Boolean, onClick: () -> Unit) {
    val palette = LocalDualPalette.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val note = when (place.kind) {
        StoragePlace.Kind.CHOOSE -> stringResource(R.string.dualdeck_storage_choose_note)
        else -> {
            val space = if (place.free != null && place.total != null) {
                stringResource(
                    R.string.dualdeck_storage_free,
                    Formatter.formatShortFileSize(context, place.free),
                    Formatter.formatShortFileSize(context, place.total),
                )
            } else {
                null
            }
            if (place.kind == StoragePlace.Kind.FOLDER) listOfNotNull(place.paths.first(), space).joinToString("  ·  ") else space.orEmpty()
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (ringed || focused) Modifier.border(3.dp, DualAccents.AccentLight, shape) else Modifier)
            .padding(3.dp)
            .chiclet(palette, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(24.dp)
                .border(3.dp, if (selected) DualAccents.Accent else palette.muted.copy(alpha = 0.6f), CircleShape)
                .padding(5.dp)
                .then(if (selected) Modifier.clip(CircleShape).background(DualAccents.Accent) else Modifier),
        )
        Column(Modifier.weight(1f)) {
            Text(place.title, color = palette.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note.isNotEmpty()) {
                Text(note, color = palette.muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (place.free != null && place.total != null && place.total > 0) {
                Spacer(Modifier.height(6.dp))
                // How full it is.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.emptySlot),
                ) {
                    val used = 1f - place.free.toFloat() / place.total
                    Box(
                        Modifier
                            .fillMaxWidth(used.coerceIn(0.02f, 1f))
                            .fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent))),
                    )
                }
            }
        }
    }
}

/** The Storage page in Settings: the places, with a word on games already installed. */
@Composable
fun DualStorageSettings() {
    DualThemeProvider {
        val palette = LocalDualPalette.current
        val chooser = rememberStorageChooser()
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(
                stringResource(R.string.dualdeck_storage_install_to),
                color = palette.muted,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )
            StoragePlaces(chooser)
            Text(
                stringResource(R.string.dualdeck_storage_existing),
                color = palette.muted,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, top = 12.dp),
            )
        }
    }
}
