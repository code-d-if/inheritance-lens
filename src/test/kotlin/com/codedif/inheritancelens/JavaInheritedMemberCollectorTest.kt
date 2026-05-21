package com.codedif.inheritancelens

import com.codedif.inheritancelens.codevision.JavaInheritedMembersCodeVisionProvider
import com.codedif.inheritancelens.codevision.formatInheritedMembersHint
import com.codedif.inheritancelens.editor.blendWithBackground
import com.codedif.inheritancelens.editor.classDeclarationAnchor
import com.codedif.inheritancelens.editor.fontStyleFor
import com.codedif.inheritancelens.editor.formatInheritanceLensSummaryRowText
import com.codedif.inheritancelens.editor.formatInheritedGhostRowText
import com.codedif.inheritancelens.editor.ghostRowAnchorFor
import com.codedif.inheritancelens.editor.shouldShowGhostRows
import com.codedif.inheritancelens.model.InheritedMemberKind
import com.codedif.inheritancelens.model.JavaInheritedMemberCollector
import com.codedif.inheritancelens.settings.DisplayMode
import com.codedif.inheritancelens.settings.DEFAULT_EXCLUDED_CLASSES
import com.codedif.inheritancelens.settings.GhostRowStyle
import com.codedif.inheritancelens.settings.InheritanceDepth
import com.codedif.inheritancelens.settings.InheritanceLensSettings
import com.intellij.ide.highlighter.JavaFileType
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiJavaFile
import com.intellij.psi.util.PsiTreeUtil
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
        assertTrue(state.showInstanceMembers)
        assertTrue(state.showStaticMembers)
        assertEquals(
            setOf("java.lang.Object", "java.lang.Record", "java.lang.Enum", "java.lang.annotation.Annotation"),
            state.excludedClasses.toTokenSet()
        )
        assertEquals("Summary only", DisplayMode.CODE_VISION_ONLY.toString())
    }

    fun testLegacyDefaultExcludedClassesMigratesOnLoad() {
        val settings = InheritanceLensSettings()

        settings.loadState(InheritanceLensSettings.State(excludedClasses = "java.lang.Object"))

        assertEquals(DEFAULT_EXCLUDED_CLASSES, settings.state.excludedClasses)
    }

    fun testCustomExcludedClassesRemainUnchangedOnLoad() {
        val settings = InheritanceLensSettings()
        val customExcludedClasses = "java.lang.Object, com.example.FrameworkBase"

        settings.loadState(InheritanceLensSettings.State(excludedClasses = customExcludedClasses))

        assertEquals(customExcludedClasses, settings.state.excludedClasses)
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
        assertEquals(
            "Inherited: 2 methods · 1 field · 1 static method · 2 static fields",
            formatInheritedMembersHint(
                methodCount = 2,
                fieldCount = 1,
                staticMethodCount = 1,
                staticFieldCount = 2
            )
        )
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

    fun testSummaryAnchorUsesTopLevelDeclarationLineAmongMultipleClasses() {
        assertSummaryAnchorLine(
            text = """
            class Base {
                public void inherited() {}
            }

            class First extends Base {
            }

            class Second extends Base {
            }
            """.trimIndent(),
            className = "Second",
            expectedLineText = "class Second extends Base {",
            expectedIndentColumns = 0
        )
    }

    fun testSummaryAnchorUsesNestedClassDeclarationLine() {
        assertSummaryAnchorLine(
            text = """
            class Base {
                public void inherited() {}
            }

            class Outer {
                class Inner extends Base {
                }
            }
            """.trimIndent(),
            className = "Inner",
            expectedLineText = "class Inner extends Base {",
            expectedIndentColumns = 4
        )
    }

    fun testSummaryAnchorUsesNestedRecordDeclarationLine() {
        assertSummaryAnchorLine(
            text = """
            interface Named {
                default String label() { return ""; }
            }

            class Outer {
                record InnerRecord() implements Named {
                }
            }
            """.trimIndent(),
            className = "InnerRecord",
            expectedLineText = "record InnerRecord() implements Named {",
            expectedIndentColumns = 4
        )
    }

    fun testGhostMethodAnchorForEmptyNestedClassFallsBackInsideClassBody() {
        assertGhostAnchorLine(
            text = """
            class Base {
                public void inherited() {}
            }

            class Outer {
                class Inner extends Base {
                }
            }
            """.trimIndent(),
            className = "Inner",
            kind = InheritedMemberKind.METHOD,
            expectedLineText = "    }",
            expectedShowAbove = true
        )
    }

    fun testGhostMethodAnchorForNestedRecordIgnoresSyntheticMethods() {
        assertGhostAnchorLine(
            text = """
            interface Tagged {
                default String tag() { return ""; }
            }

            class Outer {
                record Snapshot(String name) implements Tagged {
                }
            }
            """.trimIndent(),
            className = "Snapshot",
            kind = InheritedMemberKind.METHOD,
            expectedLineText = "    }",
            expectedShowAbove = true
        )
    }

    fun testGhostMethodAnchorForNestedRecordUsesRealLocalMethod() {
        assertGhostAnchorLine(
            text = """
            interface Tagged {
                default String tag() { return ""; }
            }

            class Outer {
                record Snapshot(String name) implements Tagged {
                    String localLabel() { return name; }
                }
            }
            """.trimIndent(),
            className = "Snapshot",
            kind = InheritedMemberKind.METHOD,
            expectedLineText = "        String localLabel() { return name; }",
            expectedShowAbove = true
        )
    }

    fun testGhostFieldAnchorForNestedRecordIgnoresHeaderComponent() {
        assertGhostAnchorLine(
            text = """
            interface HasCode {
                String CODE = "code";
            }

            class Outer {
                record Snapshot(String name) implements HasCode {
                }
            }
            """.trimIndent(),
            className = "Snapshot",
            kind = InheritedMemberKind.FIELD,
            expectedLineText = "    }",
            expectedShowAbove = true
        )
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
        assertEquals(setOf("validate", "label", "utility"), report.names(InheritedMemberKind.METHOD))
        assertEquals(
            "public static void utility();",
            report.members.first { it.name == "utility" }.renderedSignature
        )
    }

    fun testCollectsInitializedSuperclassFields() {
        val child = configureChild(
            """
            class Base {
                public int id = 42;
                protected String name = "base";
                public static final String TYPE = "base";
                public int uninitialized;
            }

            class Child extends Base {
            }
            """.trimIndent()
        )

        val report = JavaInheritedMemberCollector.collect(child, settings())

        assertEquals(setOf("TYPE", "id", "name", "uninitialized"), report.names(InheritedMemberKind.FIELD))
        assertEquals(
            "public static final String TYPE;",
            report.members.first { it.name == "TYPE" }.renderedSignature
        )
        assertTrue(report.members.first { it.name == "TYPE" }.isStatic)
    }

    fun testFiltersInstanceAndStaticMembersIndependently() {
        val child = configureChild(
            """
            class Base {
                public int id;
                public static final String TYPE = "base";
                public void validate() {}
                public static void utility() {}
            }

            class Child extends Base {
            }
            """.trimIndent()
        )

        val staticOnly = JavaInheritedMemberCollector.collect(
            child,
            settings().copy(showInstanceMembers = false)
        )
        val instanceOnly = JavaInheritedMemberCollector.collect(
            child,
            settings().copy(showStaticMembers = false)
        )
        val fieldsOnly = JavaInheritedMemberCollector.collect(
            child,
            settings().copy(showMethods = false)
        )
        val methodsOnly = JavaInheritedMemberCollector.collect(
            child,
            settings().copy(showFields = false)
        )

        assertEquals(setOf("TYPE"), staticOnly.names(InheritedMemberKind.FIELD))
        assertEquals(setOf("utility"), staticOnly.names(InheritedMemberKind.METHOD))
        assertEquals(setOf("id"), instanceOnly.names(InheritedMemberKind.FIELD))
        assertEquals(setOf("validate"), instanceOnly.names(InheritedMemberKind.METHOD))
        assertEquals(setOf("id", "TYPE"), fieldsOnly.names(InheritedMemberKind.FIELD))
        assertTrue(fieldsOnly.names(InheritedMemberKind.METHOD).isEmpty())
        assertTrue(methodsOnly.names(InheritedMemberKind.FIELD).isEmpty())
        assertEquals(setOf("validate", "utility"), methodsOnly.names(InheritedMemberKind.METHOD))
    }

    fun testHiddenInstanceFieldSuppressesDeeperStaticField() {
        val child = configureChild(
            """
            class Grandparent {
                public static String token;
            }

            class Parent extends Grandparent {
                public String token;
            }

            class Child extends Parent {
            }
            """.trimIndent()
        )

        val report = JavaInheritedMemberCollector.collect(
            child,
            settings().copy(showInstanceMembers = false, showStaticMembers = true)
        )

        assertTrue(report.isEmpty)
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

    fun testRecordBaseClassIsExcludedByDefaultButInterfacesRemainVisible() {
        val child = configureChild(
            """
            interface Auditable {
                default void audit(String action) {}
            }

            record Child() implements Auditable {
            }
            """.trimIndent()
        )

        val report = JavaInheritedMemberCollector.collect(child, settings())

        assertEquals(setOf("audit"), report.names(InheritedMemberKind.METHOD))
        assertTrue(report.names(InheritedMemberKind.FIELD).isEmpty())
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

    private fun assertSummaryAnchorLine(
        text: String,
        className: String,
        expectedLineText: String,
        expectedIndentColumns: Int
    ) {
        val file = myFixture.configureByText(JavaFileType.INSTANCE, text) as PsiJavaFile
        val psiClass = PsiTreeUtil.findChildrenOfType(file, PsiClass::class.java)
            .first { it.name == className }
        val anchor = classDeclarationAnchor(psiClass, myFixture.editor, project)

        assertEquals(expectedLineText, lineTextAt(anchor.offset).trim())
        assertEquals(expectedIndentColumns, anchor.indentColumns)
    }

    private fun assertGhostAnchorLine(
        text: String,
        className: String,
        kind: InheritedMemberKind,
        expectedLineText: String,
        expectedShowAbove: Boolean
    ) {
        val file = myFixture.configureByText(JavaFileType.INSTANCE, text) as PsiJavaFile
        val psiClass = PsiTreeUtil.findChildrenOfType(file, PsiClass::class.java)
            .first { it.name == className }
        val anchor = ghostRowAnchorFor(psiClass, kind)

        assertNotNull(anchor)
        assertEquals(expectedLineText, lineTextAt(anchor!!.offset))
        assertEquals(expectedShowAbove, anchor.showAbove)
    }

    private fun lineTextAt(offset: Int): String {
        val document = myFixture.editor.document
        val lineNumber = document.getLineNumber(offset)
        return document.charsSequence
            .subSequence(document.getLineStartOffset(lineNumber), document.getLineEndOffset(lineNumber))
            .toString()
    }

    private fun settings(): InheritanceLensSettings.State =
        InheritanceLensSettings.State()

    private fun com.codedif.inheritancelens.model.InheritedMemberReport.names(kind: InheritedMemberKind): Set<String> =
        members.filter { it.kind == kind }.mapTo(linkedSetOf()) { it.name }

    private fun String.toTokenSet(): Set<String> =
        split(',', '\n', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
}
