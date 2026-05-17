package com.codedif.inheritancelens.codevision

import com.intellij.codeInsight.codeVision.settings.CodeVisionGroupSettingProvider

class InheritanceLensCodeVisionGroupSettingProvider : CodeVisionGroupSettingProvider {
    override val groupId: String = JavaInheritedMembersCodeVisionProvider.GROUP_ID
    override val groupName: String = "Inheritance Lens"
    override val description: String =
        "Shows inherited Java methods and fields, with optional ghost rows for the selected class."
}
