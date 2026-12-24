package app.ledger.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import app.ledger.LedgerApp
import app.ledger.ui.theme.LedgerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

private val avatarCache = HashMap<String, ImageBitmap>()

/** Profile picture (a data: URL or an https URL), or initials while it loads. */
@Composable
fun Avatar(name: String?, url: String?, size: Dp) {
    var image by remember(url) { mutableStateOf(url?.let { avatarCache[it] }) }
    LaunchedEffect(url) {
        if (url == null || image != null) return@LaunchedEffect
        image = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = if (url.startsWith("data:")) {
                    Base64.decode(url.substringAfter(","), Base64.DEFAULT)
                } else if (url.startsWith("https://")) {
                    LedgerApp.instance.api.http.newCall(Request.Builder().url(url).build()).execute().use { it.body.bytes() }
                } else null
                bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            }.getOrNull()
        }?.also { avatarCache[url] = it }
    }
    Box(Modifier.size(size).clip(CircleShape).background(LedgerColors.Surface2), contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else {
            Text(initials(name), fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Medium, color = LedgerColors.Text)
        }
    }
}

fun initials(name: String?): String {
    val source = name?.takeIf { it.isNotBlank() } ?: "U"
    val parts = source.split(Regex("[\\s@._-]+")).filter { it.isNotBlank() }
    return if (parts.size >= 2) "${parts[0][0]}${parts[1][0]}".uppercase() else source.take(2).uppercase()
}
