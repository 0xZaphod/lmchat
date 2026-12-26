package dev.lmchat.ui.components

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

private fun matchRanges(text: String, query: String?): List<IntRange> {
    val needle = query?.trim().orEmpty()
    if (needle.isEmpty()) return emptyList()
    val ranges = mutableListOf<IntRange>()
    var start = 0
    while (start <= text.length - needle.length) {
        val index = text.indexOf(needle, start, ignoreCase = true)
        if (index < 0) break
        ranges += index until (index + needle.length)
        start = index + needle.length
    }
    return ranges
}

fun highlightAnnotated(
    text: String,
    query: String?,
    background: Color,
    activeBackground: Color = background,
    activeOccurrence: Int? = null,
): AnnotatedString {
    val ranges = matchRanges(text, query)
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        ranges.forEachIndexed { index, range ->
            val color = if (index == activeOccurrence) activeBackground else background
            addStyle(SpanStyle(background = color), range.first, range.last + 1)
        }
    }
}

fun highlightSpanned(
    spanned: Spanned,
    query: String?,
    background: Int,
    activeBackground: Int = background,
    activeOccurrence: Int? = null,
): Spanned {
    val ranges = matchRanges(spanned.toString(), query)
    if (ranges.isEmpty()) return spanned
    val builder = SpannableStringBuilder(spanned)
    ranges.forEachIndexed { index, range ->
        builder.setSpan(
            BackgroundColorSpan(if (index == activeOccurrence) activeBackground else background),
            range.first,
            range.last + 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
    return builder
}
