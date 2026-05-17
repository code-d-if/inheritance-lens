package com.codedif.inheritancelens

import com.codedif.inheritancelens.codevision.JavaInheritedMembersCodeVisionProvider
import com.codedif.inheritancelens.codevision.formatInheritedMembersHint
import com.codedif.inheritancelens.editor.blendWithBackground
import com.codedif.inheritancelens.editor.fontStyleFor
import com.codedif.inheritancelens.editor.formatInheritanceLensSummaryRowText
import com.codedif.inheritancelens.editor.formatInheritedGhostRowText
import com.codedif.inheritancelens.editor.shouldShowGhostRows
import com.codedif.inheritancelens.model.InheritedMemberKind
import com.codedif.inheritancelens.model.JavaInheritedMemberCollector
import com.codedif.inheritancelens.settings.DisplayMode
import com.codedif.inheritancelens.settings.GhostRowStyle
import com.codedif.inheritancelens.settings.InheritanceDepth
import com.codedif.inheritancelens.settings.InheritanceLensSettings
import com.intellij.ide.highlighter.JavaFileType
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiJavaFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.awt.Color
import java.awt.Font

class JavaInheritedMemberCollectorTest : BasePlatformTestCase() {
    fun testDefaultSettingsStartCollapsedHybridSummary() {
        val state = InheritanceLensSettings.State()

        assertEquals(DisplayMode.HYBRID, state.displayMode)
        assertTrue(state.collapseGhostRowsByDefault)
        assertEquals(88, state.inheritedTextScalePercent)
        assertEquals(65, state.inheritedTextOpacityPercent)
        assertEquals("Summary only", DisplayMode.CODE_VISION_ONLY.toString())
    }

    fun testGhostRowTextShowsMemberBeforeInheritedLabel() {
        assertEquals(
            "protected String label(int);   // inherited from Base",
            formatInheritedGhostRowText(
                renderedSignature = "protected String label(int);",
                sourceClassName = "Base",
                style = GhostRowStyle.MUTED_WITH_LABEL
            )
        )
        assertEquals(
            "protected String label(int);",
            formatInheritedGhostRowText(
                renderedSignature = "protected String label(int);",
                sourceClassName = "Base",
                style = GhostRowStyle.TEXT_ONLY
            )
        )
        assertEquals("Signature only", GhostRowStyle.TEXT_ONLY.toString())
    }

    fun testGhostRowStylesHaveDistinctRenderingHints() {
        assertEquals(Font.ITALIC, fontStyleFor(GhostRowStyle.MUTED_WITH_LABEL))
        assertEquals(Font.BOLD, fontStyleFor(GhostRowStyle.ACCENT))
        assertEquals(Font.PLAIN, fontStyleFor(GhostRowStyle.TEXT_ONLY))
    }

    fun testCodeVisionHintIsClearlyInherited() {
        assertEquals("Inherited: 2 methods · 1 field", formatInheritedMembersHint(2, 1))
    }

    fun testSummaryRowTextShowsCollapsedAndExpandedState() {
        assertEquals(
            "[+] Inherited: 2 methods · 1 field",
            formatInheritanceLensSummaryRowText("Inherited: 2 methods · 1 field", expandable = true, expanded = false)
        )
        assertEquals(
            "[-] Inherited: 2 methods · 1 field",
            formatInheritanceLensSummaryRowText("Inherited: 2 methods · 1 field", expandable = true, expanded = true)
        )
        assertEquals(
            "Inherited: 2 methods · 1 field",
            formatInheritanceLensSummaryRowText("Inherited: 2 methods · 1 field", expandable = false, expanded = false)
        )
    }

    fun testHybridCollapseRules() {
        assertFalse(shouldShowGhostRows(DisplayMode.HYBRID, collapseGhostRowsByDefault = true, classToggled = false))
        assertTrue(shouldShowGhostRows(DisplayMode.HYBRID, collapseGhostRowsByDefault = true, classToggled = true))
        assertTrue(shouldShowGhostRows(DisplayMode.HYBRID, collapseGhostRowsByDefault = false, classToggled = false))
        assertFalse(shouldShowGhostRows(DisplayMode.HYBRID, collapseGhostRowsByDefault = false, classToggled = true))
        assertTrue(shouldShowGhostRows(DisplayMode.GHOST_ROWS, collapseGhostRowsByDefault = true, classToggled = false))
        assertFalse(shouldShowGhostRows(DisplayMode.CODE_VISION_ONLY, collapseGhostRowsByDefault = false, classToggled = true))
    }

    fun testInheritedTextColorBlendsWithBackground() {
        assertEquals(Color(100, 150, 200), blendWithBackground(Color(100, 150, 200), Color.WHITE, 100))
        assertEquals(Color(177, 202, 227), blendWithBackground(Color(100, 150, 200), Color.WHITE, 50))
    }

    fun testSettingsNormalizeDensityControls() {
        val settings = InheritanceLensSettings.getInstance()
        val previousState = settings.state.copy()

        try {
            settings.loadState(
                previousState.copy(
                    maxRowsPerClass = 999,
                    inheritedTextScalePercent = 10,
                    inheritedTextOpacityPercent = 999
                )
            )

            assertEquals(500, settings.state.maxRowsPerClass)
            assertEquals(60, settings.state.inheritedTextScalePercent)
            assertEquals(100, settings.state.inheritedTextOpacityPercent)
        } finally {
            settings.loadState(previousState)
        }
    }

    fun testCodeVisionHintIsProducedForChildClass() {
        val child = configureChild(
            """
            class Base {
                public int id;
                protected String name;
                public void validate() {}
                protected String label(int id) { return ""; }
            }

            class Child extends Base {
                public void send() {}
            }
            """.trimIndent()
        )
        val settings = InheritanceLensSettings.getInstance()
        val previousState = settings.state.copy()

        try {
            settings.loadState(previousState.copy(displayMode = DisplayMode.CODE_VISION_ONLY))

            assertEquals(
                "Inherited: 2 methods · 2 fields",
                JavaInheritedMembersCodeVisionProvider().getHint(child, child.containingFile)
            )
        } finally {
            settings.loadState(previousState)
        }
    }

    fun testCollectsVisibleSuperclassMethodsAndFields() {
        val child = configureChild(
            """
            class Base {
                public int id;
                protected String name;
                private String secret;
                public void validate() {}
                protected String label(int id) { return ""; }
                private void hidden() {}
                public static void utility() {}
            }

            class Child extends Base {
                public void send() {}
            }
            """.trimIndent()
        )

        val report = JavaInheritedMemberCollector.collect(child, settings())

        assertEquals(setOf("id", "name"), report.names(InheritedMemberKind.FIELD))
        assertEquals(setOf("validate", "label"), report.names(InheritedMemberKind.METHOD))
    }

    fun testExcludesOverriddenMethodsAndShadowedFields() {
        val child = configureChild(
            """
            class Base {
                public int id;
                public int version;
                public void validate() {}
                public void audit() {}
            }

            class Child extends Base {
                private int id;
                @Override public void validate() {}
            }
            """.trimIndent()
        )

        val report = JavaInheritedMemberCollector.collect(child, settings())

        assertEquals(setOf("version"), report.names(InheritedMemberKind.FIELD))
        assertEquals(setOf("audit"), report.names(InheritedMemberKind.METHOD))
    }

    fun testCollectsInterfaceDefaultMethods() {
        val child = configureChild(
            """
            interface Auditable {
                default void audit(String action) {}
            }

            class Child implements Auditable {
            }
            """.trimIndent()
        )

        val report = JavaInheritedMemberCollector.collect(child, settings())

        assertEquals(setOf("audit"), report.names(InheritedMemberKind.METHOD))
    }

    fun testExcludesObjectMembersByDefault() {
        val child = configureChild(
            """
            class Child {
            }
            """.trimIndent()
        )

        val report = JavaInheritedMemberCollector.collect(child, settings())

        assertTrue(report.isEmpty)
    }

    fun testDirectDepthExcludesGrandparentMembers() {
        val child = configureChild(
            """
            class Grandparent {
                public void grandparentMethod() {}
            }

            class Parent extends Grandparent {
                public void parentMethod() {}
            }

            class Child extends Parent {
            }
            """.trimIndent()
        )

        val report = JavaInheritedMemberCollector.collect(
            child,
            settings().copy(inheritanceDepth = InheritanceDepth.DIRECT)
        )

        assertEquals(setOf("parentMethod"), report.names(InheritedMemberKind.METHOD))
    }

    private fun configureChild(text: String): PsiClass {
        val file = myFixture.configureByText(JavaFileType.INSTANCE, text) as PsiJavaFile
        return file.classes.first { it.name == "Child" }
    }

    private fun settings(): InheritanceLensSettings.State =
        InheritanceLensSettings.State()

    private fun com.codedif.inheritancelens.model.InheritedMemberReport.names(kind: InheritedMemberKind): Set<String> =
        members.filter { it.kind == kind }.mapTo(linkedSetOf()) { it.name }
}
