package com.codedif.inheritancelens.editor

import com.codedif.inheritancelens.model.InheritedMember
import com.codedif.inheritancelens.settings.GhostRowStyle
import com.intellij.openapi.editor.EditorCustomElementRenderer
import com.intellij.openapi.editor.Inlay
import com.intellij.openapi.editor.colors.EditorFontType
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.pom.Navigatable
import com.intellij.psi.PsiMember
import com.intellij.psi.SmartPsiElementPointer
import java.awt.Color
import java.awt.Font
import java.awt.Graphics
import java.awt.Rectangle

private const val HORIZONTAL_PADDING = 24
private const val ACCENT_BAR_WIDTH = 3
private const val ACCENT_BAR_GAP = 8

class InheritedMemberInlayRenderer(
    private val row: InheritedGhostRow
) : EditorCustomElementRenderer {
    fun navigate() {
        val target = row.memberPointer.element?.navigationElement
        if (target is Navigatable) {
            target.navigate(true)
        }
    }

    override fun calcWidthInPixels(inlay: Inlay<*>): Int {
        val editor = inlay.editor
        val metrics = editor.contentComponent.getFontMetrics(scaledEditorFont(inlay, row.fontStyle, row.textScalePercent))
        val accentWidth = if (row.accentBar) ACCENT_BAR_WIDTH + ACCENT_BAR_GAP else 0
        return metrics.stringWidth(row.text) + row.indentColumns * metrics.charWidth(' ') + HORIZONTAL_PADDING + accentWidth
    }

    override fun calcHeightInPixels(inlay: Inlay<*>): Int =
        inlay.editor.lineHeight

    override fun paint(inlay: Inlay<*>, g: Graphics, targetRegion: Rectangle, textAttributes: TextAttributes) {
        val editor = inlay.editor
        val font = scaledEditorFont(inlay, row.fontStyle, row.textScalePercent)
        val metrics = g.getFontMetrics(font)
        val baseX = targetRegion.x + row.indentColumns * metrics.charWidth(' ')
        val accentColor = inheritedTextColor(
            foreground = row.color ?: textAttributes.foregroundColor ?: editor.colorsScheme.defaultForeground,
            background = editor.colorsScheme.defaultBackground,
            opacityPercent = row.opacityPercent
        )
        val oldFont = g.font
        val oldColor = g.color
        val x = if (row.accentBar) {
            g.color = accentColor
            g.fillRect(
                baseX,
                targetRegion.y + 3,
                ACCENT_BAR_WIDTH,
                (targetRegion.height - 6).coerceAtLeast(1)
            )
            baseX + ACCENT_BAR_WIDTH + ACCENT_BAR_GAP
        } else {
            baseX
        }
        val y = targetRegion.y + ((targetRegion.height - metrics.height) / 2) + metrics.ascent

        g.font = font
        g.color = accentColor
        g.drawString(row.text, x, y)
        g.font = oldFont
        g.color = oldColor
    }
}

class InheritanceLensSummaryInlayRenderer(
    private val row: InheritanceLensSummaryRow
) : EditorCustomElementRenderer {
    val classKey: String?
        get() = row.classKey

    override fun calcWidthInPixels(inlay: Inlay<*>): Int {
        val editor = inlay.editor
        val metrics = editor.contentComponent.getFontMetrics(scaledEditorFont(inlay, Font.ITALIC, row.textScalePercent))
        return metrics.stringWidth(row.text) + row.indentColumns * metrics.charWidth(' ') + HORIZONTAL_PADDING
    }

    override fun calcHeightInPixels(inlay: Inlay<*>): Int =
        inlay.editor.lineHeight

    override fun paint(inlay: Inlay<*>, g: Graphics, targetRegion: Rectangle, textAttributes: TextAttributes) {
        val editor = inlay.editor
        val font = scaledEditorFont(inlay, Font.ITALIC, row.textScalePercent)
        val metrics = g.getFontMetrics(font)
        val x = targetRegion.x + row.indentColumns * metrics.charWidth(' ')
        val y = targetRegion.y + ((targetRegion.height - metrics.height) / 2) + metrics.ascent

        val oldFont = g.font
        val oldColor = g.color
        g.font = font
        g.color = inheritedTextColor(
            foreground = row.color ?: textAttributes.foregroundColor ?: editor.colorsScheme.defaultForeground,
            background = editor.colorsScheme.defaultBackground,
            opacityPercent = row.opacityPercent
        )
        g.drawString(row.text, x, y)
        g.font = oldFont
        g.color = oldColor
    }
}

private fun scaledEditorFont(inlay: Inlay<*>, style: Int, scalePercent: Int): Font {
    val baseFont = inlay.editor.colorsScheme.getFont(EditorFontType.PLAIN)
    return baseFont.deriveFont(style, baseFont.size2D * (scalePercent.coerceIn(60, 100) / 100f))
}

private fun inheritedTextColor(foreground: Color, background: Color, opacityPercent: Int): Color {
    return blendWithBackground(
        foreground = foreground,
        background = background,
        opacityPercent = opacityPercent
    )
}

internal fun blendWithBackground(foreground: Color, background: Color, opacityPercent: Int): Color {
    val opacity = opacityPercent.coerceIn(20, 100) / 100.0
    val inverse = 1.0 - opacity
    return Color(
        (foreground.red * opacity + background.red * inverse).toInt(),
        (foreground.green * opacity + background.green * inverse).toInt(),
        (foreground.blue * opacity + background.blue * inverse).toInt()
    )
}

data class InheritanceLensSummaryRow(
    val text: String,
    val indentColumns: Int,
    val color: Color?,
    val textScalePercent: Int,
    val opacityPercent: Int,
    val classKey: String?
)

data class InheritedGhostRow(
    val inheritedMember: InheritedMember,
    val memberPointer: SmartPsiElementPointer<PsiMember>,
    val text: String,
    val indentColumns: Int,
    val color: Color?,
    val fontStyle: Int,
    val accentBar: Boolean,
    val textScalePercent: Int,
    val opacityPercent: Int
) {
    companion object {
        fun from(
            inheritedMember: InheritedMember,
            memberPointer: SmartPsiElementPointer<PsiMember>,
            indentColumns: Int,
            style: GhostRowStyle,
            color: Color,
            textScalePercent: Int,
            opacityPercent: Int
        ): InheritedGhostRow {
            return InheritedGhostRow(
                inheritedMember = inheritedMember,
                memberPointer = memberPointer,
                text = formatInheritedGhostRowText(
                    renderedSignature = inheritedMember.renderedSignature,
                    sourceClassName = inheritedMember.sourceClassName,
                    style = style
                ),
                indentColumns = indentColumns,
                color = if (style == GhostRowStyle.TEXT_ONLY) null else color,
                fontStyle = fontStyleFor(style),
                accentBar = style == GhostRowStyle.ACCENT,
                textScalePercent = textScalePercent,
                opacityPercent = opacityPercent
            )
        }
    }
}

internal fun fontStyleFor(style: GhostRowStyle): Int =
    when (style) {
        GhostRowStyle.MUTED_WITH_LABEL -> Font.ITALIC
        GhostRowStyle.ACCENT -> Font.BOLD
        GhostRowStyle.TEXT_ONLY -> Font.PLAIN
    }

internal fun formatInheritedGhostRowText(
    renderedSignature: String,
    sourceClassName: String,
    style: GhostRowStyle
): String {
    if (style == GhostRowStyle.TEXT_ONLY) return renderedSignature

    val label = when (style) {
        GhostRowStyle.ACCENT -> "inherited from $sourceClassName"
        GhostRowStyle.MUTED_WITH_LABEL -> "inherited from $sourceClassName"
        GhostRowStyle.TEXT_ONLY -> error("Signature-only rows do not use an inherited label")
    }
    return "$renderedSignature   // $label"
}
