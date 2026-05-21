package com.codedif.inheritancelens.codevision

import com.codedif.inheritancelens.editor.InheritanceLensEditorService
import com.codedif.inheritancelens.model.InheritedMemberReport
import com.codedif.inheritancelens.model.JavaInheritedMemberCollector
import com.codedif.inheritancelens.settings.DisplayMode
import com.codedif.inheritancelens.settings.InheritanceLensSettings
import com.intellij.codeInsight.codeVision.CodeVisionRelativeOrdering
import com.intellij.codeInsight.hints.codeVision.CodeVisionProviderBase
import com.intellij.lang.java.JavaLanguage
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.DumbService
import com.intellij.psi.PsiAnonymousClass
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiTypeParameter
import java.awt.event.MouseEvent

class JavaInheritedMembersCodeVisionProvider : CodeVisionProviderBase() {
    override fun acceptsFile(file: PsiFile): Boolean =
        file.language == JavaLanguage.INSTANCE

    override fun acceptsElement(element: PsiElement): Boolean =
        element is PsiClass && element !is PsiTypeParameter && element !is PsiAnonymousClass

    override fun getHint(element: PsiElement, file: PsiFile): String? {
        val psiClass = element as? PsiClass ?: return null
        val settings = InheritanceLensSettings.getInstance().state
        if (settings.displayMode == DisplayMode.GHOST_ROWS) return null
        if (DumbService.isDumb(file.project)) return null

        val report = JavaInheritedMemberCollector.collect(psiClass, settings)
        if (report.isEmpty) return null

        return formatInheritedMembersHint(report)
    }

    override fun handleClick(editor: Editor, element: PsiElement, event: MouseEvent?) {
        val psiClass = element as? PsiClass ?: return
        if (InheritanceLensSettings.getInstance().state.displayMode == DisplayMode.CODE_VISION_ONLY) return
        psiClass.project.service<InheritanceLensEditorService>().toggleClass(editor, psiClass)
    }

    override val name: String = "Inherited members"

    override val relativeOrderings: List<CodeVisionRelativeOrdering> =
        listOf(CodeVisionRelativeOrdering.CodeVisionRelativeOrderingFirst)

    override val id: String = ID

    override val groupId: String = GROUP_ID

    companion object {
        const val ID: String = "inheritance.lens.java.inherited.members"
        const val GROUP_ID: String = "inheritance.lens"
    }
}

internal fun formatInheritedMembersHint(report: InheritedMemberReport): String =
    formatInheritedMembersHint(
        methodCount = report.instanceMethodCount,
        fieldCount = report.instanceFieldCount,
        staticMethodCount = report.staticMethodCount,
        staticFieldCount = report.staticFieldCount
    )

internal fun formatInheritedMembersHint(
    methodCount: Int,
    fieldCount: Int,
    staticMethodCount: Int = 0,
    staticFieldCount: Int = 0
): String =
    buildList {
        if (methodCount > 0) add("$methodCount ${"method".pluralize(methodCount)}")
        if (fieldCount > 0) add("$fieldCount ${"field".pluralize(fieldCount)}")
        if (staticMethodCount > 0) add("$staticMethodCount static ${"method".pluralize(staticMethodCount)}")
        if (staticFieldCount > 0) add("$staticFieldCount static ${"field".pluralize(staticFieldCount)}")
    }.joinToString(" · ", prefix = "Inherited: ")

private fun String.pluralize(count: Int): String =
    if (count == 1) this else "${this}s"
