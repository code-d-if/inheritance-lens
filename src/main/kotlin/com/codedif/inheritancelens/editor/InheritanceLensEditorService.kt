package com.codedif.inheritancelens.editor

import com.codedif.inheritancelens.codevision.formatInheritedMembersHint
import com.codedif.inheritancelens.model.InheritedMember
import com.codedif.inheritancelens.model.InheritedMemberKind
import com.codedif.inheritancelens.model.JavaInheritedMemberCollector
import com.codedif.inheritancelens.settings.DisplayMode
import com.codedif.inheritancelens.settings.InheritanceLensSettings
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorCustomElementRenderer
import com.intellij.openapi.editor.Inlay
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.editor.event.EditorMouseEvent
import com.intellij.openapi.editor.event.EditorMouseListener
import com.intellij.openapi.editor.event.EditorMouseMotionListener
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.JavaRecursiveElementWalkingVisitor
import com.intellij.psi.PsiAnonymousClass
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiJavaFile
import com.intellij.psi.SmartPointerManager
import com.intellij.psi.PsiTypeParameter
import com.intellij.openapi.util.TextRange
import com.intellij.util.Alarm
import java.awt.Color
import java.awt.Cursor
import java.util.WeakHashMap

private const val EDITOR_REFRESH_DELAY_MILLIS = 200

internal fun shouldShowGhostRows(
    displayMode: DisplayMode,
    collapseGhostRowsByDefault: Boolean,
    classToggled: Boolean
): Boolean =
    when (displayMode) {
        DisplayMode.GHOST_ROWS -> true
        DisplayMode.CODE_VISION_ONLY -> false
        DisplayMode.HYBRID -> if (collapseGhostRowsByDefault) classToggled else !classToggled
    }

internal fun formatInheritanceLensSummaryRowText(summaryText: String, expandable: Boolean, expanded: Boolean): String {
    if (!expandable) return summaryText
    return if (expanded) "[-] $summaryText" else "[+] $summaryText"
}

internal data class ClassDeclarationAnchor(
    val offset: Int,
    val indentColumns: Int
)

internal data class GhostRowAnchor(
    val offset: Int,
    val showAbove: Boolean
)

internal fun classDeclarationAnchor(psiClass: PsiClass, editor: Editor, project: Project): ClassDeclarationAnchor {
    val document = editor.document
    val declarationOffset = psiClass.nameIdentifier?.textRange?.startOffset
        ?: psiClass.textRange.startOffset
    val safeOffset = declarationOffset.coerceIn(0, document.textLength)
    val lineNumber = document.getLineNumber(safeOffset)

    return ClassDeclarationAnchor(
        offset = document.getLineStartOffset(lineNumber),
        indentColumns = leadingColumnsAt(declarationOffset, editor, project).coerceAtLeast(0)
    )
}

internal fun ghostRowAnchorFor(psiClass: PsiClass, kind: InheritedMemberKind): GhostRowAnchor? =
    when (kind) {
        InheritedMemberKind.FIELD -> {
            val lastFieldRange = psiClass.fields
                .mapNotNull { it.realBodyRangeInside(psiClass) }
                .maxByOrNull { it.endOffset }
            if (lastFieldRange != null) {
                GhostRowAnchor(lastFieldRange.endOffset, showAbove = false)
            } else {
                psiClass.bodyEndAnchor()
            }
        }
        InheritedMemberKind.METHOD -> {
            val firstMethodRange = psiClass.methods
                .asSequence()
                .filter { !it.isConstructor }
                .mapNotNull { it.realBodyRangeInside(psiClass) }
                .minByOrNull { it.startOffset }
            if (firstMethodRange != null) {
                GhostRowAnchor(firstMethodRange.startOffset, showAbove = true)
            } else {
                val lastConstructorRange = psiClass.constructors
                    .mapNotNull { it.realBodyRangeInside(psiClass) }
                    .maxByOrNull { it.endOffset }
                if (lastConstructorRange != null) {
                    GhostRowAnchor(lastConstructorRange.endOffset, showAbove = false)
                } else {
                    psiClass.bodyEndAnchor()
                }
            }
        }
    }

@Service(Service.Level.PROJECT)
class InheritanceLensEditorService(private val project: Project) : Disposable {
    private val installedEditors = WeakHashMap<Editor, Boolean>()
    private val inlaysByEditor = WeakHashMap<Editor, MutableList<Inlay<*>>>()
    private val pendingRefreshRequestsByEditor = WeakHashMap<Editor, Runnable>()
    private val smartRefreshScheduledByEditor = WeakHashMap<Editor, Boolean>()
    private val toggledClassKeysByEditor = WeakHashMap<Editor, MutableSet<String>>()
    private val refreshAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)

    fun install() {
        val connection = project.messageBus.connect(this)
        connection.subscribe(
            FileEditorManagerListener.FILE_EDITOR_MANAGER,
            object : FileEditorManagerListener {
                override fun fileOpened(source: FileEditorManager, file: VirtualFile) {
                    source.getEditors(file)
                        .filterIsInstance<TextEditor>()
                        .forEach { registerEditor(it.editor) }
                }
            }
        )

        val fileEditorManager = FileEditorManager.getInstance(project)
        for (file in fileEditorManager.openFiles) {
            fileEditorManager.getEditors(file)
                .filterIsInstance<TextEditor>()
                .forEach { registerEditor(it.editor) }
        }
    }

    fun toggleClass(editor: Editor, psiClass: PsiClass) {
        registerEditor(editor)
        val key = ApplicationManager.getApplication().runReadAction<String> { psiClass.stableKey() }
        toggleClassKey(editor, key)
    }

    private fun toggleClassKey(editor: Editor, key: String) {
        val toggled = toggledClassKeysByEditor.getOrPut(editor) { linkedSetOf() }
        if (!toggled.add(key)) {
            toggled.remove(key)
        }
        scheduleRefresh(editor, 0)
    }

    fun refreshOpenEditors() {
        val fileEditorManager = FileEditorManager.getInstance(project)
        for (file in fileEditorManager.openFiles) {
            fileEditorManager.getEditors(file)
                .filterIsInstance<TextEditor>()
                .forEach { textEditor ->
                    registerEditor(textEditor.editor)
                    scheduleRefresh(textEditor.editor)
                }
        }
    }

    override fun dispose() {
        for (inlays in inlaysByEditor.values) {
            inlays.forEach { it.dispose() }
        }
        inlaysByEditor.clear()
        pendingRefreshRequestsByEditor.clear()
        smartRefreshScheduledByEditor.clear()
        toggledClassKeysByEditor.clear()
        installedEditors.clear()
    }

    private fun registerEditor(editor: Editor) {
        if (installedEditors.put(editor, true) != null) return
        val defaultCursor = editor.contentComponent.cursor

        editor.addEditorMouseListener(
            object : EditorMouseListener {
                override fun mouseClicked(event: EditorMouseEvent) {
                    when (val renderer = event.inlay?.renderer) {
                        is InheritedMemberInlayRenderer -> {
                            renderer.navigate()
                            event.consume()
                        }
                        is InheritanceLensSummaryInlayRenderer -> {
                            val classKey = renderer.classKey ?: return
                            toggleClassKey(editor, classKey)
                            event.consume()
                        }
                    }
                }

                override fun mouseExited(event: EditorMouseEvent) {
                    editor.contentComponent.cursor = defaultCursor
                }
            },
            this
        )

        editor.addEditorMouseMotionListener(
            object : EditorMouseMotionListener {
                override fun mouseMoved(event: EditorMouseEvent) {
                    editor.contentComponent.cursor = if (event.inlay?.renderer.isClickableInheritanceLensRenderer()) {
                        Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                    } else {
                        defaultCursor
                    }
                }
            },
            this
        )

        editor.document.addDocumentListener(
            object : DocumentListener {
                override fun documentChanged(event: DocumentEvent) {
                    scheduleRefresh(editor, EDITOR_REFRESH_DELAY_MILLIS)
                }
            },
            this
        )

        scheduleRefresh(editor, 0)
    }

    private fun EditorCustomElementRenderer?.isClickableInheritanceLensRenderer(): Boolean =
        this is InheritedMemberInlayRenderer ||
            (this is InheritanceLensSummaryInlayRenderer && classKey != null)

    private fun scheduleRefresh(editor: Editor, delayMillis: Int = EDITOR_REFRESH_DELAY_MILLIS) {
        pendingRefreshRequestsByEditor.remove(editor)?.let { refreshAlarm.cancelRequest(it) }

        val request = Runnable {
            pendingRefreshRequestsByEditor.remove(editor)
            if (!project.isDisposed && !editor.isDisposed) {
                refreshEditorWhenDocumentCommitted(editor)
            }
        }
        pendingRefreshRequestsByEditor[editor] = request
        refreshAlarm.addRequest(request, delayMillis)
    }

    private fun refreshEditorWhenDocumentCommitted(editor: Editor) {
        val documentManager = PsiDocumentManager.getInstance(project)
        documentManager.performForCommittedDocument(editor.document) {
            if (!project.isDisposed && !editor.isDisposed) {
                if (DumbService.isDumb(project)) {
                    scheduleRefreshWhenSmart(editor)
                } else {
                    refreshEditor(editor)
                }
            }
        }
    }

    private fun scheduleRefreshWhenSmart(editor: Editor) {
        if (smartRefreshScheduledByEditor.put(editor, true) == true) return

        DumbService.getInstance(project).runWhenSmart {
            smartRefreshScheduledByEditor.remove(editor)
            if (!project.isDisposed && !editor.isDisposed) {
                scheduleRefresh(editor, 0)
            }
        }
    }

    private fun refreshEditor(editor: Editor) {
        if (DumbService.isDumb(project)) {
            scheduleRefreshWhenSmart(editor)
            return
        }

        val scrollState = EditorScrollState.capture(editor)
        try {
            clearEditor(editor)

            val settings = InheritanceLensSettings.getInstance().state

            val rows = ApplicationManager.getApplication().runReadAction<List<RowPlacement>> {
                val psiFile = PsiDocumentManager.getInstance(project).getPsiFile(editor.document) as? PsiJavaFile
                    ?: return@runReadAction emptyList()
                val smartPointerManager = SmartPointerManager.getInstance(project)
                val placements = mutableListOf<RowPlacement>()

                psiFile.accept(
                    object : JavaRecursiveElementWalkingVisitor() {
                        override fun visitClass(aClass: PsiClass) {
                            super.visitClass(aClass)
                            if (aClass is PsiAnonymousClass || aClass is PsiTypeParameter) return

                            val report = JavaInheritedMemberCollector.collect(aClass, settings)
                            val limitedMembers = report.members.take(settings.maxRowsPerClass)
                            if (report.isEmpty) return

                            val classKey = aClass.stableKey()
                            val classToggled = toggledClassKeysByEditor[editor]?.contains(classKey) == true
                            val showGhostRows = shouldShowGhostRows(
                                displayMode = settings.displayMode,
                                collapseGhostRowsByDefault = settings.collapseGhostRowsByDefault,
                                classToggled = classToggled
                            )
                            val inheritedColor = Color(settings.inheritedColorRgb)
                            val declarationAnchor = classDeclarationAnchor(aClass, editor, project)
                            if (settings.displayMode == DisplayMode.HYBRID || settings.displayMode == DisplayMode.CODE_VISION_ONLY) {
                                val expandable = settings.displayMode == DisplayMode.HYBRID
                                placements += RowPlacement(
                                    offset = declarationAnchor.offset,
                                    showAbove = true,
                                    priority = 20_000,
                                    renderer = InheritanceLensSummaryInlayRenderer(
                                        InheritanceLensSummaryRow(
                                            text = formatInheritanceLensSummaryRowText(
                                                summaryText = formatInheritedMembersHint(report),
                                                expandable = expandable,
                                                expanded = showGhostRows
                                            ),
                                            indentColumns = declarationAnchor.indentColumns,
                                            color = inheritedColor,
                                            textScalePercent = settings.inheritedTextScalePercent,
                                            opacityPercent = settings.inheritedTextOpacityPercent,
                                            classKey = if (expandable) classKey else null
                                        )
                                    )
                                )
                            }

                            if (showGhostRows) {
                                val indentColumns = classBodyIndentColumns(aClass, editor)
                                placements += limitedMembers
                                    .groupBy { it.kind }
                                    .flatMap { (kind, inheritedMembers) ->
                                        val anchor = ghostRowAnchorFor(aClass, kind) ?: return@flatMap emptyList()
                                        inheritedMembers.mapIndexed { index, member ->
                                            RowPlacement(
                                                offset = anchor.offset,
                                                showAbove = anchor.showAbove,
                                                priority = 10_000 - index,
                                                renderer = InheritedMemberInlayRenderer(
                                                    InheritedGhostRow.from(
                                                        inheritedMember = member,
                                                        memberPointer = smartPointerManager.createSmartPsiElementPointer(member.member),
                                                        indentColumns = indentColumns,
                                                        style = settings.ghostRowStyle,
                                                        color = inheritedColor,
                                                        textScalePercent = settings.inheritedTextScalePercent,
                                                        opacityPercent = settings.inheritedTextOpacityPercent
                                                    )
                                                )
                                            )
                                        }
                                    }
                            }
                        }
                    }
                )

                placements
            }

            if (rows.isEmpty()) return

            val inlays = mutableListOf<Inlay<*>>()
            editor.inlayModel.execute(true) {
                for (placement in rows) {
                    val inlay = editor.inlayModel.addBlockElement(
                        placement.offset,
                        false,
                        placement.showAbove,
                        placement.priority,
                        placement.renderer
                    )
                    if (inlay != null) {
                        inlays += inlay
                    }
                }
            }
            inlaysByEditor[editor] = inlays
        } finally {
            scrollState.restore(editor)
        }
    }

    private fun clearEditor(editor: Editor) {
        inlaysByEditor.remove(editor)?.forEach { it.dispose() }
    }

    private fun classBodyIndentColumns(psiClass: PsiClass, editor: Editor): Int {
        val firstMemberRange = sequenceOf(
            psiClass.fields.asSequence(),
            psiClass.methods.asSequence(),
            psiClass.innerClasses.asSequence()
        )
            .flatten()
            .mapNotNull { it.realBodyRangeInside(psiClass) }
            .minByOrNull { it.startOffset }
        if (firstMemberRange != null) {
            return leadingColumnsAt(firstMemberRange.startOffset, editor).coerceAtLeast(0)
        }
        return classDeclarationAnchor(psiClass, editor, project).indentColumns + editor.settings.getTabSize(project)
    }

    private fun leadingColumnsAt(offset: Int, editor: Editor): Int =
        leadingColumnsAt(offset, editor, project)

    private fun PsiClass.stableKey(): String =
        qualifiedName ?: "${containingFile?.virtualFile?.path}:${textRange.startOffset}:${name}"

    private data class RowPlacement(
        val offset: Int,
        val showAbove: Boolean,
        val priority: Int,
        val renderer: EditorCustomElementRenderer
    )

    private data class EditorScrollState(
        val verticalOffset: Int,
        val horizontalOffset: Int
    ) {
        fun restore(editor: Editor) {
            if (editor.isDisposed) return

            val scrollingModel = editor.scrollingModel
            scrollingModel.disableAnimation()
            try {
                scrollingModel.scrollVertically(verticalOffset)
                scrollingModel.scrollHorizontally(horizontalOffset)
            } finally {
                scrollingModel.enableAnimation()
            }
        }

        companion object {
            fun capture(editor: Editor): EditorScrollState =
                EditorScrollState(
                    verticalOffset = editor.scrollingModel.verticalScrollOffset,
                    horizontalOffset = editor.scrollingModel.horizontalScrollOffset
                )
        }
    }
}

private data class ClassBodyRange(
    val startOffset: Int,
    val endOffset: Int
)

private fun PsiClass.bodyEndAnchor(): GhostRowAnchor? {
    val bodyRange = bodyRange()
    if (bodyRange != null) {
        return GhostRowAnchor(bodyRange.endOffset, showAbove = true)
    }

    val declarationRange = nameIdentifier?.textRange
        ?: textRange
        ?: return null
    return GhostRowAnchor(declarationRange.startOffset, showAbove = true)
}

private fun PsiClass.bodyRange(): ClassBodyRange? {
    val startOffset = lBrace?.textRange?.endOffset ?: return null
    val endOffset = rBrace?.textRange?.startOffset ?: return null
    if (endOffset < startOffset) return null
    return ClassBodyRange(startOffset, endOffset)
}

private fun PsiElement.realBodyRangeInside(psiClass: PsiClass): TextRange? {
    if (!isPhysical) return null
    val range = textRange ?: return null
    if (range.length <= 0) return null

    val classRange = psiClass.textRange ?: return null
    if (range.startOffset < classRange.startOffset || range.endOffset > classRange.endOffset) return null

    val bodyRange = psiClass.bodyRange() ?: return null
    if (range.startOffset < bodyRange.startOffset || range.endOffset > bodyRange.endOffset) return null

    return range
}

private fun leadingColumnsAt(offset: Int, editor: Editor, project: Project): Int {
    val document = editor.document
    val lineNumber = document.getLineNumber(offset.coerceIn(0, document.textLength))
    val lineStart = document.getLineStartOffset(lineNumber)
    val chars = document.charsSequence
    var columns = 0
    var index = lineStart
    while (index < chars.length && index < offset) {
        when (chars[index]) {
            ' ' -> columns += 1
            '\t' -> columns += editor.settings.getTabSize(project)
            else -> return columns
        }
        index += 1
    }
    return columns
}
