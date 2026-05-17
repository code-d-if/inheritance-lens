package com.codedif.inheritancelens.model

import com.intellij.psi.PsiMember

enum class InheritedMemberKind {
    METHOD,
    FIELD
}

enum class MemberVisibility(val rank: Int, val label: String) {
    PUBLIC(0, "public"),
    PROTECTED(1, "protected"),
    PACKAGE_LOCAL(2, "package-private")
}

data class InheritedMember(
    val kind: InheritedMemberKind,
    val name: String,
    val lookupKey: String,
    val renderedSignature: String,
    val sourceClassName: String,
    val sourceClassQualifiedName: String?,
    val visibility: MemberVisibility,
    val member: PsiMember
)

data class InheritedMemberReport(
    val members: List<InheritedMember>
) {
    val methodCount: Int = members.count { it.kind == InheritedMemberKind.METHOD }
    val fieldCount: Int = members.count { it.kind == InheritedMemberKind.FIELD }
    val isEmpty: Boolean = members.isEmpty()
}
