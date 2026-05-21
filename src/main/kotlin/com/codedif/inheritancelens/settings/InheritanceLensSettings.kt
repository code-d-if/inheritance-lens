package com.codedif.inheritancelens.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.util.xmlb.XmlSerializerUtil

internal const val DEFAULT_INHERITED_COLOR_RGB = 0x6B7280
internal const val DEFAULT_EXCLUDED_CLASSES =
    "java.lang.Object, java.lang.Record, java.lang.Enum, java.lang.annotation.Annotation"
private const val LEGACY_DEFAULT_EXCLUDED_CLASSES = "java.lang.Object"

enum class DisplayMode(val label: String) {
    HYBRID("Hybrid"),
    GHOST_ROWS("Ghost rows"),
    CODE_VISION_ONLY("Summary only");

    override fun toString(): String = label
}

enum class InheritanceDepth(val label: String) {
    FULL("Full useful ancestry"),
    DIRECT("Direct parents only");

    override fun toString(): String = label
}

enum class GhostRowStyle(val label: String) {
    MUTED_WITH_LABEL("Muted with inherited label"),
    ACCENT("Accent color"),
    TEXT_ONLY("Signature only");

    override fun toString(): String = label
}

@State(
    name = "InheritanceLensSettings",
    storages = [Storage("inheritanceLens.xml")]
)
@Service(Service.Level.APP)
class InheritanceLensSettings : PersistentStateComponent<InheritanceLensSettings.State> {
    data class State(
        var displayMode: DisplayMode = DisplayMode.HYBRID,
        var showMethods: Boolean = true,
        var showFields: Boolean = true,
        var showInstanceMembers: Boolean = true,
        var showStaticMembers: Boolean = true,
        var inheritanceDepth: InheritanceDepth = InheritanceDepth.FULL,
        var ghostRowStyle: GhostRowStyle = GhostRowStyle.MUTED_WITH_LABEL,
        var maxRowsPerClass: Int = 40,
        var inheritedTextScalePercent: Int = 88,
        var inheritedTextOpacityPercent: Int = 65,
        var collapseGhostRowsByDefault: Boolean = true,
        var inheritedColorRgb: Int = DEFAULT_INHERITED_COLOR_RGB,
        var excludedClasses: String = DEFAULT_EXCLUDED_CLASSES,
        var excludedPackagePrefixes: String = ""
    )

    private var state = State()

    override fun getState(): State = state

    override fun loadState(state: State) {
        XmlSerializerUtil.copyBean(state, this.state)
        migrateLegacyDefaultExclusions()
        normalize()
    }

    fun update(block: (State) -> Unit) {
        block(state)
        normalize()
    }

    private fun normalize() {
        state.maxRowsPerClass = state.maxRowsPerClass.coerceIn(1, 500)
        state.inheritedTextScalePercent = state.inheritedTextScalePercent.coerceIn(60, 100)
        state.inheritedTextOpacityPercent = state.inheritedTextOpacityPercent.coerceIn(20, 100)
    }

    private fun migrateLegacyDefaultExclusions() {
        if (state.excludedClasses == LEGACY_DEFAULT_EXCLUDED_CLASSES) {
            state.excludedClasses = DEFAULT_EXCLUDED_CLASSES
        }
    }

    companion object {
        fun getInstance(): InheritanceLensSettings = service()
    }
}
