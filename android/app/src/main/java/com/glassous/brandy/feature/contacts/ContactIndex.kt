package com.glassous.brandy.feature.contacts

import android.icu.text.Transliterator
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassous.brandy.data.model.FriendDto

internal data class ContactSection(
    val letter: String,
    val items: List<FriendDto>,
)

internal object ContactIndex {
    private val hanToLatin by lazy {
        runCatching { Transliterator.getInstance("Han-Latin; Latin-ASCII") }.getOrNull()
    }

    val allLetters: List<String> = ('A'..'Z').map { it.toString() } + "#"

    fun sortKey(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return "~"
        val converted = runCatching { hanToLatin?.transliterate(trimmed) }.getOrNull() ?: trimmed
        return converted.trim().uppercase()
    }

    fun sectionLetter(name: String): String {
        val key = sortKey(name)
        val first = key.firstOrNull() ?: return "#"
        return if (first in 'A'..'Z') first.toString() else "#"
    }

    fun group(friends: List<FriendDto>): List<ContactSection> {
        val keyed = friends.map { friend ->
            val name = friend.displayName
            val key = sortKey(name)
            val letter = key.firstOrNull()?.takeIf { it in 'A'..'Z' }?.toString() ?: "#"
            Triple(letter, key, friend)
        }
        return keyed
            .groupBy { it.first }
            .entries
            .sortedWith(compareBy<Map.Entry<String, List<Triple<String, String, FriendDto>>>> {
                if (it.key == "#") 1 else 0
            }.thenBy { it.key })
            .map { (letter, list) ->
                ContactSection(
                    letter = letter,
                    items = list.sortedWith(compareBy<Triple<String, String, FriendDto>> { it.second }.thenBy { it.third.displayName })
                        .map { it.third },
                )
            }
    }
}

@Composable
internal fun AlphabetIndexBar(
    letters: List<String>,
    activeLetters: Set<String>,
    selectedLetter: String?,
    onSelect: (String) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var heightPx by remember { mutableIntStateOf(0) }

    fun letterAt(y: Float): String? {
        if (letters.isEmpty() || heightPx <= 0) return null
        val index = ((y / heightPx.toFloat()) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        return letters[index]
    }

    Column(
        modifier = modifier
            .width(24.dp)
            .padding(vertical = 4.dp)
            .onSizeChanged { heightPx = it.height }
            .pointerInput(letters) {
                detectTapGestures { offset ->
                    letterAt(offset.y)?.let {
                        onSelect(it)
                        onRelease()
                    }
                }
            }
            .pointerInput(letters) {
                detectVerticalDragGestures(
                    onDragStart = { offset -> letterAt(offset.y)?.let(onSelect) },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        letterAt(change.position.y)?.let(onSelect)
                    },
                    onDragEnd = { onRelease() },
                    onDragCancel = { onRelease() },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        letters.forEach { letter ->
            val isSelected = letter == selectedLetter
            val hasItems = letter in activeLetters
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .background(
                        color = if (isSelected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = letter,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = if (isSelected || hasItems) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = when {
                        isSelected -> MaterialTheme.colorScheme.onPrimary
                        hasItems -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    },
                )
            }
        }
    }
}

@Composable
internal fun IndexBubbleOverlay(letter: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(64.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
        shadowElevation = 6.dp,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxHeight()) {
            Text(
                text = letter,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}
