package org.opensanum.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.opensanum.designsystem.theme.ClinicalMono
import org.opensanum.designsystem.theme.EditorialSerif
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.conversation.CitationRef

/**
 * Safe incremental Markdown renderer: supports headings, lists, blockquotes, code blocks,
 * simple tables, bold/italic/inline-code, and verified [E#] citation chips.
 * Never parses HTML, never runs JS, and never auto-opens URLs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    citations: List<CitationRef> = emptyList(),
    onCitationClick: (CitationRef) -> Unit = {},
) {
    val lines = markdown.lines()
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val accentColor = MaterialTheme.colorScheme.primary

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            val leadingSpaces = line.takeWhile { it == ' ' }.length
            val indentLevel = (leadingSpaces / 2).coerceIn(0, 3)
            when {
                trimmed.startsWith("```") -> {
                    val lang = trimmed.removePrefix("```").trim()
                    val codeLines = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        codeLines += lines[i]
                        i++
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            if (lang.isNotEmpty()) {
                                Text(
                                    text = lang.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.mono(),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            Text(
                                text = codeLines.joinToString("\n"),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = ClinicalMono),
                                color = textColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                                    .horizontalScroll(rememberScrollState()),
                            )
                        }
                    }
                }

                trimmed.matches(Regex("""^([-*_])\1{2,}$""")) -> {
                    OpenSanumHairlineDivider(modifier = Modifier.padding(vertical = 4.dp))
                }

                trimmed.startsWith("|") && trimmed.count { it == '|' } >= 2 -> {
                    val tableRows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        val rowText = lines[i].trim()
                        if (!rowText.matches(Regex("""^\|[\s\-:|]+\|?$"""))) {
                            tableRows += rowText.trim('|').split('|').map { it.trim() }
                        }
                        i++
                    }
                    i--
                    if (tableRows.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                        ) {
                            Column {
                                tableRows.forEachIndexed { rowIdx, cells ->
                                    val rowBg = if (rowIdx == 0) {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    } else {
                                        Color.Transparent
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(rowBg)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        cells.forEach { cell ->
                                            Text(
                                                text = parseInlineStyles(cell, inlineCodeBg, accentColor),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (rowIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                                color = textColor,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                    if (rowIdx < tableRows.lastIndex) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = OpenSanumTheme.colors.subtleBorder,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                trimmed.startsWith(">") -> {
                    val quoteLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        quoteLines += lines[i].trim().removePrefix(">").trimStart()
                        i++
                    }
                    i--
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(accentColor),
                            )
                            Text(
                                text = parseInlineStyles(quoteLines.joinToString("\n"), inlineCodeBg, accentColor),
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                }

                trimmed.startsWith("##### ") || trimmed.startsWith("#### ") -> {
                    val heading = trimmed.removePrefix("##### ").removePrefix("#### ")
                    Text(
                        text = parseInlineStyles(heading, inlineCodeBg, accentColor),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = textColor,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                trimmed.startsWith("### ") -> {
                    Text(
                        text = parseInlineStyles(trimmed.removePrefix("### "), inlineCodeBg, accentColor),
                        style = MaterialTheme.typography.titleMedium,
                        color = textColor,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                trimmed.startsWith("## ") || trimmed.startsWith("# ") -> {
                    val heading = trimmed.removePrefix("## ").removePrefix("# ")
                    Text(
                        text = parseInlineStyles(heading, inlineCodeBg, accentColor),
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = EditorialSerif),
                        color = textColor,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") -> {
                    val bullet = if (indentLevel == 0) "•" else "◦"
                    Row(
                        modifier = Modifier.padding(start = (2 + indentLevel * 14).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(bullet, color = accentColor, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = parseInlineStyles(trimmed.drop(2), inlineCodeBg, accentColor),
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                        )
                    }
                }

                Regex("""^\d+\.\s+.*""").matches(trimmed) -> {
                    val dotIdx = trimmed.indexOf('.')
                    val num = trimmed.substring(0, dotIdx + 1)
                    val body = trimmed.substring(dotIdx + 1).trimStart()
                    Row(
                        modifier = Modifier.padding(start = (2 + indentLevel * 14).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = num,
                            color = accentColor,
                            style = MaterialTheme.typography.bodyMedium.mono().copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Text(
                            text = parseInlineStyles(body, inlineCodeBg, accentColor),
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                        )
                    }
                }

                trimmed.isNotEmpty() -> {
                    Text(
                        text = parseInlineStyles(line, inlineCodeBg, accentColor),
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor,
                    )
                }
            }
            i++
        }

        if (citations.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                citations.forEach { citation ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onCitationClick(citation) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "[${citation.evidenceId}]",
                                style = MaterialTheme.typography.labelSmall.mono().copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "${citation.documentName} · p.${citation.pageNumber + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parseInlineStyles(
    text: String,
    codeBg: Color,
    accentColor: Color,
): AnnotatedString = buildAnnotatedString {
    appendInlineStyled(text, codeBg, accentColor)
}

private fun AnnotatedString.Builder.appendInlineStyled(
    text: String,
    codeBg: Color,
    accentColor: Color,
) {
    var idx = 0
    while (idx < text.length) {
        when {
            text.startsWith("***", idx) -> {
                val end = text.indexOf("***", idx + 3)
                if (end > idx + 3) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic))
                    appendInlineStyled(text.substring(idx + 3, end), codeBg, accentColor)
                    pop()
                    idx = end + 3
                } else {
                    append("***")
                    idx += 3
                }
            }

            text.startsWith("**", idx) -> {
                val end = text.indexOf("**", idx + 2)
                if (end > idx + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    appendInlineStyled(text.substring(idx + 2, end), codeBg, accentColor)
                    pop()
                    idx = end + 2
                } else {
                    append("**")
                    idx += 2
                }
            }

            text.startsWith("__", idx) -> {
                val end = text.indexOf("__", idx + 2)
                if (end > idx + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    appendInlineStyled(text.substring(idx + 2, end), codeBg, accentColor)
                    pop()
                    idx = end + 2
                } else {
                    append("__")
                    idx += 2
                }
            }

            text.startsWith("~~", idx) -> {
                val end = text.indexOf("~~", idx + 2)
                if (end > idx + 2) {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    appendInlineStyled(text.substring(idx + 2, end), codeBg, accentColor)
                    pop()
                    idx = end + 2
                } else {
                    append("~~")
                    idx += 2
                }
            }

            text.startsWith("`", idx) -> {
                val end = text.indexOf("`", idx + 1)
                if (end > idx + 1) {
                    pushStyle(SpanStyle(fontFamily = ClinicalMono, background = codeBg))
                    append(" ${text.substring(idx + 1, end)} ")
                    pop()
                    idx = end + 1
                } else {
                    append("`")
                    idx += 1
                }
            }

            text.startsWith("*", idx) -> {
                val end = text.indexOf("*", idx + 1)
                if (end > idx + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    appendInlineStyled(text.substring(idx + 1, end), codeBg, accentColor)
                    pop()
                    idx = end + 1
                } else {
                    append("*")
                    idx += 1
                }
            }

            text.startsWith("_", idx) && (idx == 0 || !text[idx - 1].isLetterOrDigit()) -> {
                val end = text.indexOf("_", idx + 1)
                if (end > idx + 1 && (end + 1 == text.length || !text[end + 1].isLetterOrDigit())) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    appendInlineStyled(text.substring(idx + 1, end), codeBg, accentColor)
                    pop()
                    idx = end + 1
                } else {
                    append("_")
                    idx += 1
                }
            }

            text[idx] == '[' -> {
                val linkMatch = Regex("""^\[([^\]]+)\]\(([^)]+)\)""").find(text.substring(idx))
                val citeMatch = Regex("""^\[(E\d+)\]""").find(text.substring(idx))
                when {
                    linkMatch != null -> {
                        pushStyle(SpanStyle(color = accentColor, textDecoration = TextDecoration.Underline))
                        append(linkMatch.groupValues[1])
                        pop()
                        idx += linkMatch.value.length
                    }
                    citeMatch != null -> {
                        pushStyle(SpanStyle(fontFamily = ClinicalMono, fontWeight = FontWeight.SemiBold, color = accentColor))
                        append(citeMatch.value)
                        pop()
                        idx += citeMatch.value.length
                    }
                    else -> {
                        append(text[idx])
                        idx++
                    }
                }
            }

            else -> {
                append(text[idx])
                idx++
            }
        }
    }
}
