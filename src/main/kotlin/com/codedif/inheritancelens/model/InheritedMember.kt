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
    val isStatic: Boolean,
    val member: PsiMember
)

data class InheritedMemberReport(
    val members: List<InheritedMember>
) {
    val instanceMethodCount: Int = members.count { it.kind == InheritedMemberKind.METHOD && !it.isStatic }
    val instanceFieldCount: Int = members.count { it.kind == InheritedMemberKind.FIELD && !it.isStatic }
    val staticMethodCount: Int = members.count { it.kind == InheritedMemberKind.METHOD && it.isStatic }
    val staticFieldCount: Int = members.count { it.kind == InheritedMemberKind.FIELD && it.isStatic }
    val methodCount: Int = instanceMethodCount + staticMethodCount
    val fieldCount: Int = instanceFieldCount + staticFieldCount
    val isEmpty: Boolean = members.isEmpty()
}
