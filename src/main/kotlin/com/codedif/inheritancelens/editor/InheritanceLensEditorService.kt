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
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.JavaRecursiveElementWalkingVisitor
import com.intellij.psi.PsiAnonymousClass
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiJavaFile
import com.intellij.psi.SmartPointerManager
import java.awt.Color
import java.awt.Cursor
import java.util.WeakHashMap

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

@Service(Service.Level.PROJECT)
class InheritanceLensEditorService(private val project: Project) : Disposable {
    private val installedEditors = WeakHashMap<Editor, Boolean>()
    private val inlaysByEditor = WeakHashMap<Editor, MutableList<Inlay<*>>>()
    private val toggledClassKeysByEditor = WeakHashMap<Editor, MutableSet<String>>()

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
        refreshEditor(editor)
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
                    scheduleRefresh(editor)
                }
            },
            this
        )

        scheduleRefresh(editor)
    }

    private fun EditorCustomElementRenderer?.isClickableInheritanceLensRenderer(): Boolean =
        this is InheritedMemberInlayRenderer ||
            (this is InheritanceLensSummaryInlayRenderer && classKey != null)

    private fun scheduleRefresh(editor: Editor) {
        ApplicationManager.getApplication().invokeLater {
            if (!project.isDisposed && !editor.isDisposed) {
                refreshEditor(editor)
            }
        }
    }

    private fun refreshEditor(editor: Editor) {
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
                        if (aClass is PsiAnonymousClass) return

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
                        if (settings.displayMode == DisplayMode.HYBRID || settings.displayMode == DisplayMode.CODE_VISION_ONLY) {
                            val expandable = settings.displayMode == DisplayMode.HYBRID
                            placements += RowPlacement(
                                offset = aClass.textRange.startOffset,
                                showAbove = true,
                                priority = 20_000,
                                renderer = InheritanceLensSummaryInlayRenderer(
                                    InheritanceLensSummaryRow(
                                        text = formatInheritanceLensSummaryRowText(
                                            summaryText = formatInheritedMembersHint(report.methodCount, report.fieldCount),
                                            expandable = expandable,
                                            expanded = showGhostRows
                                        ),
                                        indentColumns = classDeclarationIndentColumns(aClass, editor),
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
                                    val anchor = anchorFor(aClass, kind) ?: return@flatMap emptyList()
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
    }

    private fun clearEditor(editor: Editor) {
        inlaysByEditor.remove(editor)?.forEach { it.dispose() }
    }

    private fun anchorFor(psiClass: PsiClass, kind: InheritedMemberKind): Anchor? =
        when (kind) {
            InheritedMemberKind.FIELD -> {
                val lastField = psiClass.fields.lastOrNull()
                if (lastField != null) Anchor(lastField.textRange.endOffset, showAbove = false)
                else Anchor(psiClass.lBrace?.textRange?.endOffset ?: psiClass.textRange.startOffset, showAbove = false)
            }
            InheritedMemberKind.METHOD -> {
                val firstMethod = psiClass.methods.firstOrNull { !it.isConstructor }
                if (firstMethod != null) Anchor(firstMethod.textRange.startOffset, showAbove = true)
                else {
                    val lastConstructor = psiClass.constructors.lastOrNull()
                    if (lastConstructor != null) Anchor(lastConstructor.textRange.endOffset, showAbove = false)
                    else Anchor(psiClass.rBrace?.textRange?.startOffset ?: psiClass.textRange.endOffset, showAbove = true)
                }
            }
        }

    private fun classDeclarationIndentColumns(psiClass: PsiClass, editor: Editor): Int =
        leadingColumnsAt(psiClass.textRange.startOffset, editor).coerceAtLeast(0)

    private fun classBodyIndentColumns(psiClass: PsiClass, editor: Editor): Int {
        val firstMember = psiClass.fields.firstOrNull()
            ?: psiClass.methods.firstOrNull()
            ?: psiClass.innerClasses.firstOrNull()
        if (firstMember != null) {
            return leadingColumnsAt(firstMember.textRange.startOffset, editor).coerceAtLeast(0)
        }
        return leadingColumnsAt(psiClass.textRange.startOffset, editor) + editor.settings.getTabSize(project)
    }

    private fun leadingColumnsAt(offset: Int, editor: Editor): Int {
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

    private fun PsiClass.stableKey(): String =
        qualifiedName ?: "${containingFile?.virtualFile?.path}:${textRange.startOffset}:${name}"

    private data class Anchor(
        val offset: Int,
        val showAbove: Boolean
    )

    private data class RowPlacement(
        val offset: Int,
        val showAbove: Boolean,
        val priority: Int,
        val renderer: EditorCustomElementRenderer
    )
}
