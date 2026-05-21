package com.codedif.inheritancelens.model

import com.codedif.inheritancelens.settings.InheritanceDepth
import com.codedif.inheritancelens.settings.InheritanceLensSettings
import com.intellij.psi.PsiAnonymousClass
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiField
import com.intellij.psi.PsiMember
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiModifier

object JavaInheritedMemberCollector {
    fun collect(psiClass: PsiClass, settings: InheritanceLensSettings.State): InheritedMemberReport {
        if (psiClass is PsiAnonymousClass) return InheritedMemberReport(emptyList())

        val excludedClasses = settings.excludedClasses.toNameSet()
        val excludedPackagePrefixes = settings.excludedPackagePrefixes.toNameSet()
        val childPackageName = psiClass.packageName()
        val seenFields = psiClass.fields.mapNotNullTo(LinkedHashSet()) { it.name }
        val seenMethods = psiClass.methods.mapTo(LinkedHashSet()) { it.lookupKey() }
        val visitedSupers = LinkedHashSet<String>()
        val members = mutableListOf<InheritedMember>()

        for (superClass in orderedSupers(psiClass, settings.inheritanceDepth)) {
            val sourceKey = superClass.stableKey()
            if (!visitedSupers.add(sourceKey)) continue
            if (superClass.isExcluded(excludedClasses, excludedPackagePrefixes)) continue

            if (settings.showFields) {
                for (field in superClass.fields) {
                    val name = field.name ?: continue
                    val visibility = field.inheritedVisibility(childPackageName) ?: continue
                    val isStatic = field.hasModifierProperty(PsiModifier.STATIC)
                    if (seenFields.add(name) && settings.shouldShowStaticState(isStatic)) {
                        members += field.toInheritedMember(superClass, visibility, isStatic)
                    }
                }
            }

            if (settings.showMethods) {
                for (method in superClass.methods) {
                    val key = method.lookupKey()
                    if (method.isConstructor) {
                        seenMethods.add(key)
                        continue
                    }
                    val visibility = method.inheritedVisibility(childPackageName) ?: continue
                    val isStatic = method.hasModifierProperty(PsiModifier.STATIC)
                    if (isStatic && superClass.isInterface) continue
                    if (seenMethods.add(key) && settings.shouldShowStaticState(isStatic)) {
                        members += method.toInheritedMember(superClass, visibility, isStatic)
                    }
                }
            }
        }

        return InheritedMemberReport(
            members.sortedWith(
                compareBy<InheritedMember> { it.kind.ordinal }
                    .thenBy { it.isStatic }
                    .thenBy { it.visibility.rank }
                    .thenBy { it.sourceClassQualifiedName ?: it.sourceClassName }
                    .thenBy { it.name }
                    .thenBy { it.lookupKey }
            )
        )
    }

    private fun orderedSupers(psiClass: PsiClass, depth: InheritanceDepth): List<PsiClass> {
        val result = mutableListOf<PsiClass>()
        val visited = LinkedHashSet<String>()

        fun visit(current: PsiClass) {
            for (superClass in current.supers) {
                if (!visited.add(superClass.stableKey())) continue
                result += superClass
                if (depth == InheritanceDepth.FULL) {
                    visit(superClass)
                }
            }
        }

        visit(psiClass)
        return result
    }

    private fun InheritanceLensSettings.State.shouldShowStaticState(isStatic: Boolean): Boolean =
        if (isStatic) showStaticMembers else showInstanceMembers

    private fun PsiField.toInheritedMember(
        sourceClass: PsiClass,
        visibility: MemberVisibility,
        isStatic: Boolean
    ): InheritedMember =
        InheritedMember(
            kind = InheritedMemberKind.FIELD,
            name = name ?: "<unnamed>",
            lookupKey = name ?: "<unnamed>",
            renderedSignature = "${renderFieldModifiers(visibility)}${type.presentableText} ${name};",
            sourceClassName = sourceClass.presentableName(),
            sourceClassQualifiedName = sourceClass.qualifiedName,
            visibility = visibility,
            isStatic = isStatic,
            member = this
        )

    private fun PsiField.renderFieldModifiers(visibility: MemberVisibility): String {
        val modifiers = mutableListOf<String>()
        visibility.keywordOrNull()?.let { modifiers += it }
        if (hasModifierProperty(PsiModifier.STATIC)) modifiers += PsiModifier.STATIC
        if (hasModifierProperty(PsiModifier.FINAL)) modifiers += PsiModifier.FINAL
        if (hasModifierProperty(PsiModifier.TRANSIENT)) modifiers += PsiModifier.TRANSIENT
        if (hasModifierProperty(PsiModifier.VOLATILE)) modifiers += PsiModifier.VOLATILE

        return modifiers.joinToString(" ").let { if (it.isEmpty()) "" else "$it " }
    }

    private fun PsiMethod.toInheritedMember(
        sourceClass: PsiClass,
        visibility: MemberVisibility,
        isStatic: Boolean
    ): InheritedMember =
        InheritedMember(
            kind = InheritedMemberKind.METHOD,
            name = name,
            lookupKey = lookupKey(),
            renderedSignature = renderMethodSignature(visibility),
            sourceClassName = sourceClass.presentableName(),
            sourceClassQualifiedName = sourceClass.qualifiedName,
            visibility = visibility,
            isStatic = isStatic,
            member = this
        )

    private fun PsiMethod.renderMethodSignature(visibility: MemberVisibility): String {
        val modifiers = mutableListOf<String>()
        visibility.keywordOrNull()?.let { modifiers += it }
        if (hasModifierProperty(PsiModifier.STATIC)) modifiers += PsiModifier.STATIC
        if (hasModifierProperty(PsiModifier.ABSTRACT)) modifiers += PsiModifier.ABSTRACT
        if (hasModifierProperty(PsiModifier.DEFAULT)) modifiers += PsiModifier.DEFAULT
        if (hasModifierProperty(PsiModifier.FINAL)) modifiers += PsiModifier.FINAL

        val modifierPrefix = modifiers.joinToString(" ").let { if (it.isEmpty()) "" else "$it " }
        val returnTypeText = returnType?.presentableText ?: "void"
        val parameterText = parameterList.parameters.joinToString(", ") { parameter ->
            parameter.type.presentableText
        }
        return "$modifierPrefix$returnTypeText $name($parameterText);"
    }

    private fun MemberVisibility.keywordOrNull(): String? =
        when (this) {
            MemberVisibility.PUBLIC -> PsiModifier.PUBLIC
            MemberVisibility.PROTECTED -> PsiModifier.PROTECTED
            MemberVisibility.PACKAGE_LOCAL -> null
        }

    private fun PsiMethod.lookupKey(): String =
        buildString {
            append(name)
            append("(")
            append(parameterList.parameters.joinToString(",") { it.type.getCanonicalText(false) })
            append(")")
        }

    private fun PsiMember.inheritedVisibility(childPackageName: String): MemberVisibility? {
        if (hasModifierProperty(PsiModifier.PRIVATE)) return null
        return when {
            hasModifierProperty(PsiModifier.PUBLIC) -> MemberVisibility.PUBLIC
            hasModifierProperty(PsiModifier.PROTECTED) -> MemberVisibility.PROTECTED
            containingClass?.packageName() == childPackageName -> MemberVisibility.PACKAGE_LOCAL
            else -> null
        }
    }

    private fun PsiClass.isExcluded(excludedClasses: Set<String>, excludedPackagePrefixes: Set<String>): Boolean {
        val qualifiedName = qualifiedName ?: return false
        if (qualifiedName in excludedClasses) return true
        return excludedPackagePrefixes.any { prefix -> qualifiedName.startsWith(prefix) }
    }

    private fun PsiClass.presentableName(): String =
        qualifiedName?.substringAfterLast('.') ?: name ?: "<anonymous>"

    private fun PsiClass.packageName(): String =
        qualifiedName?.substringBeforeLast('.', missingDelimiterValue = "") ?: ""

    private fun PsiClass.stableKey(): String =
        qualifiedName ?: "${containingFile?.virtualFile?.path}:${textRange.startOffset}:${name}"

    private fun String.toNameSet(): Set<String> =
        split(',', '\n', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
}
