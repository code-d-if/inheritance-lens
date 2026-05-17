package com.codedif.inheritancelens

import com.codedif.inheritancelens.editor.InheritanceLensEditorService
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

class InheritanceLensProjectActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        project.service<InheritanceLensEditorService>().install()
    }
}
