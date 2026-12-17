package eu.logophilia.embers.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.logophilia.embers.R
import eu.logophilia.embers.data.cover.CoverStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Amazon asks publishers for 1600x2560 (1:1.6); the CDN serves 313x500, which is
 * the same ratio after rounding. The frame matches it exactly, so [ContentScale.Crop]
 * has nothing to trim — a 2:3 frame used to shave a few pixels off the top and
 * bottom of every cover.
 */
private const val COVER_ASPECT = 1f / 1.6f

/**
 * A cached cover fetched during sync, drawn against a quiet monogram until the
 * first unmetered sync has produced one. The UI never downloads anything.
 *
 * Only the width is given; the height follows from [COVER_ASPECT].
 */
@Composable
internal fun BookCover(
    asin: String,
    title: String,
    modifier: Modifier = Modifier,
    width: Dp = 44.dp,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    var image by remember(asin) { mutableStateOf(CoverCache.get(asin)) }
    var expanded by rememberSaveable(asin) { mutableStateOf(false) }

    LaunchedEffect(asin) {
        if (image == null) image = CoverCache.load(context, asin)
    }

    val shape = RoundedCornerShape(5.dp)
    val coverSemantics = if (contentDescription == null) {
        Modifier
    } else {
        Modifier.semantics {
            this.contentDescription = contentDescription
        }
    }
    Box(
        modifier = modifier
            .width(width)
            .aspectRatio(COVER_ASPECT)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                shape = shape,
            )
            .clickable(
                onClickLabel = stringResource(R.string.cover_open),
                role = Role.Button,
                onClick = { expanded = true },
            )
            .then(coverSemantics),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = title.take(1).uppercase(),
                modifier = Modifier.clearAndSetSemantics { },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    if (expanded) {
        CoverViewerDialog(
            asin = asin,
            title = title,
            onDismiss = { expanded = false },
        )
    }
}

/**
 * A full-window cover viewer. The image is fitted inside a padded frame, and any
 * tap dismisses it; the same surface that opens on tap closes on the next tap.
 */
@Composable
private fun CoverViewerDialog(
    asin: String,
    title: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var image by remember(asin) { mutableStateOf(CoverCache.get(asin)) }
    LaunchedEffect(asin) {
        if (image == null) image = CoverCache.load(context, asin)
    }

    Dialog(
        onDismissRequest = onDismiss,
        // The window's own dim is the entire backdrop. Adding a scrim on top
        // would black the page out instead of merely pushing it behind.
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        val bitmap = image
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(R.string.cover_close),
                    onClick = onDismiss,
                )
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = title.take(1).uppercase(),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private object CoverCache {
    /**
     * The stored JPEGs are 313x500 and are shown up to 120x192 dp, so they are
     * decoded at native size: no subsampling, no upscaling in the carousel on a
     * 2x display. A byte budget is used instead of an entry count because a
     * full-size bitmap is ~626 KB. 64 MB holds about 100 covers, which is most
     * single-author catalogues, while staying well inside an entry-level phone's
     * memory class.
     */
    private const val BUDGET_BYTES = 64 * 1024 * 1024

    private val cache = object : LruCache<String, ImageBitmap>(BUDGET_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            value.width * value.height * 4
    }

    fun get(asin: String): ImageBitmap? = cache.get(asin)

    fun clear() {
        cache.evictAll()
    }

    suspend fun load(context: Context, asin: String): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(asin)?.let { return@withContext it }

        val file = File(File(context.filesDir, CoverStore.COVER_DIR), "$asin.jpg")
        if (!file.isFile) return@withContext null

        BitmapFactory.decodeFile(file.path)?.asImageBitmap()?.also { cache.put(asin, it) }
    }
}

internal fun clearCoverCache() {
    CoverCache.clear()
}
