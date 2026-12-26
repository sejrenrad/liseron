package app.liseron.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.liseron.data.Book
import app.liseron.data.ReadStatus
import coil3.compose.AsyncImage
import java.io.File

private val PLACEHOLDER_COLORS = listOf(
    0xFF5C6BC0, 0xFF26A69A, 0xFFEF5350, 0xFFAB47BC, 0xFF8D6E63, 0xFF42A5F5, 0xFF66BB6A, 0xFFFFA726, 0xFF78909C,
).map { Color(it) }

@Composable
fun BookCover(book: Book, coverFile: File?, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp))) {
        val base = PLACEHOLDER_COLORS[(book.id.hashCode() and 0x7fffffff) % PLACEHOLDER_COLORS.size]
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(base, base.copy(alpha = 0.75f)))).padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(book.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, textAlign = TextAlign.Center,
                    maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(book.authorLine, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (coverFile != null) {
            AsyncImage(model = coverFile, contentDescription = book.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookGridItem(book: Book, coverFile: File?, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(6.dp),
    ) {
        Box {
            Surface(shadowElevation = 3.dp, shape = RoundedCornerShape(6.dp)) { BookCover(book, coverFile, Modifier.fillMaxWidth()) }
            StatusBadges(book, Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
        if (book.status == ReadStatus.READING) {
            LinearProgressIndicator(
                progress = { book.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp).clip(RoundedCornerShape(2.dp)),
                drawStopIndicator = {}, gapSize = 0.dp,
            )
        }
        Text(book.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(book.authorLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookListItem(book: Book, coverFile: File?, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(book, coverFile, Modifier.width(52.dp))
        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(book.authorLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            book.series?.let {
                Text(it + (book.seriesIndex?.let { i -> " #" + formatIndex(i) } ?: ""), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                when (book.status) {
                    ReadStatus.UNREAD -> Text("Non lu", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ReadStatus.FINISHED -> Text("Terminé", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    ReadStatus.READING -> {
                        LinearProgressIndicator(progress = { book.progress }, modifier = Modifier.width(80.dp).height(3.dp), drawStopIndicator = {}, gapSize = 0.dp)
                        Text("  %.0f %%".format(book.progress * 100), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        StatusBadges(book, Modifier)
    }
}

@Composable
private fun StatusBadges(book: Book, modifier: Modifier) {
    Row(modifier) {
        if (book.favorite) Icon(Icons.Filled.Favorite, "Favori", tint = Color(0xFFE53935), modifier = Modifier.size(18.dp))
        if (book.status == ReadStatus.FINISHED) Icon(Icons.Filled.CheckCircle, "Terminé", tint = Color(0xFF43A047), modifier = Modifier.size(18.dp))
    }
}

fun formatIndex(i: Float) = if (i == i.toInt().toFloat()) i.toInt().toString() else i.toString()
