package dev.lmchat.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.text.Spanned
import android.util.TypedValue
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

private sealed interface RenderedBlock {
    data class Text(val spanned: Spanned) : RenderedBlock
    data class Code(val code: String, val language: String?) : RenderedBlock
}

internal sealed interface MarkdownSourceBlock {
    data class Text(val source: String) : MarkdownSourceBlock
    data class Code(val code: String, val language: String?) : MarkdownSourceBlock
}

private val fenceStartRegex = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
private val fenceEndRegex = Regex("^ {0,3}(`{3,}|~{3,})[ \\t]*$")

/** Separates fenced code blocks so they can scroll horizontally instead of wrapping mid-token. */
internal fun splitMarkdownBlocks(source: String): List<MarkdownSourceBlock> {
    val blocks = mutableListOf<MarkdownSourceBlock>()
    val text = StringBuilder()
    val lines = source.lineSequence().toList()

    fun flushText() {
        val trimmed = text.toString().trim('\n')
        if (trimmed.isNotBlank()) blocks += MarkdownSourceBlock.Text(trimmed)
        text.clear()
    }

    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        val match = fenceStartRegex.find(line)
        val marker = match?.groupValues?.get(1)
        val info = match?.groupValues?.get(2)?.trim().orEmpty()
        if (marker != null && (marker[0] != '`' || !info.contains('`'))) {
            val closingRun = marker[0].toString().repeat(marker.length)
            var end = index + 1
            while (end < lines.size) {
                val closeMatch = fenceEndRegex.find(lines[end])
                if (closeMatch != null) {
                    val closeRun = closeMatch.groupValues[1]
                    if (closeRun[0] == marker[0] && closeRun.length >= marker.length) break
                }
                end++
            }
            flushText()
            blocks += MarkdownSourceBlock.Code(
                code = lines.subList(index + 1, end).joinToString("\n"),
                language = info.takeWhile { !it.isWhitespace() }.ifBlank { null },
            )
            index = if (end < lines.size) end + 1 else end
            continue
        }
        text.append(line).append('\n')
        index++
    }
    flushText()
    return blocks
}

private fun renderBlocks(renderer: Markwon, source: String): List<RenderedBlock> =
    splitMarkdownBlocks(source).map { block ->
        when (block) {
            is MarkdownSourceBlock.Text -> RenderedBlock.Text(renderer.toMarkdown(block.source))
            is MarkdownSourceBlock.Code -> RenderedBlock.Code(block.code, block.language)
        }
    }

/** Pre-parse initial messages off the main thread so LazyColumn measures real text heights on its first frame. */
internal suspend fun prewarmAssistantMarkdown(
    context: Context,
    sources: List<String>,
    contentColor: Int,
    linkColor: Int,
    codeColor: Int,
    outlineColor: Int,
) = coroutineScope {
    sources.distinct().filter { it.isNotBlank() }.map { source ->
        async(Dispatchers.Default) {
            val key = RenderCacheKey(source, contentColor, linkColor, codeColor, outlineColor)
            if (BlockCache.get(key) == null) {
                val renderer = createMarkdownRenderer(context, contentColor, linkColor, codeColor, outlineColor)
                BlockCache.put(key, renderBlocks(renderer, source))
            }
        }
    }.awaitAll()
}

/** Selectable native Markdown text with horizontally scrolling code blocks and conflated streaming updates. */
@Composable
fun AssistantMarkdown(
    text: String,
    modifier: Modifier = Modifier,
    isScrolling: Boolean = false,
    highlightQuery: String? = null,
    activeOccurrence: Int? = null,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val contentColor = colors.onSurface.toArgb()
    val linkColor = colors.primary.toArgb()
    val codeColor = colors.surfaceContainerHigh.toArgb()
    val outlineColor = colors.outline.toArgb()
    val highlightColor = colors.primary.copy(alpha = 0.30f).toArgb()
    val activeHighlightColor = colors.tertiary.copy(alpha = 0.65f).toArgb()
    // Each bubble owns a renderer: table visitors have mutable state during rendering.
    val renderer = remember(context, contentColor, linkColor, codeColor, outlineColor) {
        createMarkdownRenderer(context, contentColor, linkColor, codeColor, outlineColor)
    }
    val latestText by rememberUpdatedState(text)
    val latestIsScrolling by rememberUpdatedState(isScrolling)
    val colorsKey = RenderCacheKey(text, contentColor, linkColor, codeColor, outlineColor)
    val rendered by produceState<List<RenderedBlock>?>(BlockCache.get(colorsKey), renderer) {
        var hasShown = value != null
        var shownSource: String? = if (hasShown) text else null
        snapshotFlow { latestText to latestIsScrolling }.conflate().collect { (source, scrolling) ->
            val entryKey = RenderCacheKey(source, contentColor, linkColor, codeColor, outlineColor)
            val cached = BlockCache.get(entryKey)
            if (cached != null) {
                // Never replace text already on screen during an active scroll.
                if (!scrolling || !hasShown) {
                    if (source != shownSource) {
                        value = cached
                        hasShown = true
                        shownSource = source
                    }
                }
            } else {
                // Parse off the main thread even during scroll (pure background work),
                // so cold messages never sit on raw markup or parse only after flinging.
                val parsed = withContext(Dispatchers.Default) { renderBlocks(renderer, source) }
                BlockCache.put(entryKey, parsed)
                if (!scrolling || !hasShown) {
                    if (source != shownSource) {
                        value = parsed
                        hasShown = true
                        shownSource = source
                    }
                }
            }
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rendered?.forEach { block ->
            when (block) {
                is RenderedBlock.Text -> NativeMarkdownText(
                    block.spanned, renderer, contentColor, linkColor,
                    highlightQuery, highlightColor, activeHighlightColor, activeOccurrence,
                )
                is RenderedBlock.Code -> CodeBlockCard(block.code, block.language)
            }
        }
    }
}

@Composable
private fun NativeMarkdownText(
    rendered: Spanned,
    renderer: Markwon,
    contentColor: Int,
    linkColor: Int,
    highlightQuery: String?,
    highlightColor: Int,
    activeHighlightColor: Int,
    activeOccurrence: Int?,
) {
    val typography = MaterialTheme.typography.bodyLarge
    val density = LocalDensity.current
    val fontSize = with(density) { typography.fontSize.toPx() }
    val lineSpacing = with(density) { typography.lineHeight.toPx() } - fontSize
    val displayed = remember(rendered, highlightQuery, highlightColor, activeHighlightColor, activeOccurrence) {
        if (highlightQuery.isNullOrBlank()) rendered
        else highlightSpanned(
            rendered, highlightQuery, highlightColor, activeHighlightColor, activeOccurrence,
        )
    }

    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { viewContext ->
            TextView(viewContext).apply {
                setBackgroundColor(Color.TRANSPARENT)
                setPadding(0, 0, 0, 0)
                includeFontPadding = false
                setTextIsSelectable(true)
            }
        },
        update = { view ->
            view.setTextColor(contentColor)
            view.setLinkTextColor(linkColor)
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, fontSize)
            val spacing = lineSpacing.coerceAtLeast(0f)
            // setLineSpacing requests layout even when its arguments are unchanged.
            if (view.lineSpacingExtra != spacing || view.lineSpacingMultiplier != 1f) {
                view.setLineSpacing(spacing, 1f)
            }
            if (view.tag !== displayed) {
                renderer.setParsedMarkdown(view, displayed)
                view.tag = displayed
            }
        },
    )
}

@Composable
private fun CodeBlockCard(code: String, language: String?) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            if (!language.isNullOrBlank()) {
                Text(
                    text = language,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp),
                )
            }
            SelectionContainer {
                Text(
                    text = code,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    ),
                    softWrap = false,
                )
            }
        }
    }
}

private data class RenderCacheKey(
    val source: String,
    val contentColor: Int,
    val linkColor: Int,
    val codeColor: Int,
    val outlineColor: Int,
)

/** Bounded cross-composition cache so scrolling back never re-shows raw markdown. */
private val BlockCache = object : android.util.LruCache<RenderCacheKey, List<RenderedBlock>>(2_000_000) {
    override fun sizeOf(key: RenderCacheKey, value: List<RenderedBlock>): Int =
        (key.source.length + value.sumOf { block ->
            when (block) {
                is RenderedBlock.Text -> block.spanned.length
                is RenderedBlock.Code -> block.code.length
            }
        }).coerceAtLeast(1)
}

internal fun createMarkdownRenderer(
    context: Context,
    contentColor: Int,
    linkColor: Int,
    codeColor: Int,
    outlineColor: Int,
): Markwon = Markwon.builder(context)
    .usePlugin(StrikethroughPlugin.create())
    .usePlugin(TablePlugin.create { theme ->
        val density = context.resources.displayMetrics.density
        theme.tableBorderColor(outlineColor)
            .tableBorderWidth((density).toInt().coerceAtLeast(1))
            .tableHeaderRowBackgroundColor(codeColor)
            .tableOddRowBackgroundColor(Color.TRANSPARENT)
            .tableEvenRowBackgroundColor(Color.TRANSPARENT)
            .tableCellPadding((8 * density).toInt())
    })
    .usePlugin(object : AbstractMarkwonPlugin() {
        override fun configureTheme(builder: MarkwonTheme.Builder) {
            builder.linkColor(linkColor)
                .codeTextColor(contentColor)
                .codeBlockTextColor(contentColor)
                .codeBackgroundColor(codeColor)
                .codeBlockBackgroundColor(codeColor)
                .blockQuoteColor(linkColor)
                .headingBreakHeight(0)
                .headingBreakColor(Color.TRANSPARENT)
                .thematicBreakColor(outlineColor)
                .headingTextSizeMultipliers(floatArrayOf(1.32f, 1.22f, 1.14f, 1.08f, 1f, 1f))
        }

        override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
            builder.linkResolver { view, link ->
                val uri = Uri.parse(link)
                if (uri.scheme?.lowercase() in setOf("http", "https", "mailto")) {
                    try {
                        view.context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: ActivityNotFoundException) {
                        // A device may have no browser or mail app installed.
                    }
                }
            }
        }
    })
    .build()
