package eu.logophilia.embers.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.logophilia.embers.data.cover.CoverStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A cached cover fetched during sync, drawn against a quiet monogram until the
 * first unmetered sync has produced one. The UI never downloads anything.
 */
@Composable
internal fun BookCover(
    asin: String,
    title: String,
    modifier: Modifier = Modifier,
    width: Dp = 44.dp,
    height: Dp = 66.dp,
) {
    val context = LocalContext.current
    var image by remember(asin) { mutableStateOf(CoverCache.get(asin)) }

    LaunchedEffect(asin) {
        if (image == null) image = CoverCache.load(context, asin)
    }

    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = modifier
            .size(width, height)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = title.take(1).uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private object CoverCache {
    private val cache = object : LruCache<String, ImageBitmap>(24) {}

    fun get(asin: String): ImageBitmap? = cache.get(asin)

    suspend fun load(context: Context, asin: String): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(asin)?.let { return@withContext it }

        val file = File(File(context.filesDir, CoverStore.COVER_DIR), "$asin.jpg")
        if (!file.isFile) return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)

        // Covers are 313x500; ~250 px tall is plenty for a 66 dp thumbnail.
        var sample = 1
        while (bounds.outHeight / (sample * 2) >= 240) sample *= 2

        val bitmap = BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return@withContext null

        bitmap.asImageBitmap().also { cache.put(asin, it) }
    }
}
