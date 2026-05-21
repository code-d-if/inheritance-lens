package com.codedif.inheritancelens.settings

import com.codedif.inheritancelens.editor.InheritanceLensEditorService
import com.intellij.openapi.components.service
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.project.ProjectManager
import java.awt.Color
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JColorChooser
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JSlider
import javax.swing.JSpinner
import javax.swing.JTextField
import javax.swing.SpinnerNumberModel

class InheritanceLensConfigurable : SearchableConfigurable {
    private val settings: InheritanceLensSettings
        get() = InheritanceLensSettings.getInstance()

    private var panel: JPanel? = null
    private var displayMode = JComboBox(DisplayMode.entries.toTypedArray())
    private var showMethods = JCheckBox("Show inherited methods")
    private var showFields = JCheckBox("Show inherited fields")
    private var showInstanceMembers = JCheckBox("Show instance members")
    private var showStaticMembers = JCheckBox("Show static members")
    private var inheritanceDepth = JComboBox(InheritanceDepth.entries.toTypedArray())
    private var ghostRowStyle = JComboBox(GhostRowStyle.entries.toTypedArray())
    private var maxRows = JSpinner(SpinnerNumberModel(40, 1, 500, 1))
    private var inheritedTextScale = JSlider(60, 100, 88)
    private var inheritedTextScaleValue = JLabel()
    private var inheritedTextOpacity = JSlider(20, 100, 65)
    private var inheritedTextOpacityValue = JLabel()
    private var collapseGhostRowsByDefault = JCheckBox("Start classes collapsed")
    private var colorButton = JButton("Choose color")
    private var resetColorButton = JButton("Reset")
    private var selectedColor = Color(DEFAULT_INHERITED_COLOR_RGB)
    private var excludedClasses = JTextField()
    private var excludedPackages = JTextField()

    override fun getId(): String = "inheritance.lens.settings"

    override fun getDisplayName(): String = "Inheritance Lens"

    override fun createComponent(): JComponent {
        val root = JPanel(GridBagLayout())
        panel = root

        var row = 0
        fun add(label: String, component: JComponent) {
            val labelConstraints = GridBagConstraints().apply {
                gridx = 0
                gridy = row
                anchor = GridBagConstraints.WEST
                insets.set(4, 0, 4, 12)
            }
            root.add(JLabel(label), labelConstraints)

            val componentConstraints = GridBagConstraints().apply {
                gridx = 1
                gridy = row
                weightx = 1.0
                fill = GridBagConstraints.HORIZONTAL
                insets.set(4, 0, 4, 0)
            }
            root.add(component, componentConstraints)
            row += 1
        }

        add("Display mode", displayMode)
        add("Ancestry depth", inheritanceDepth)
        add("Ghost row style", ghostRowStyle)
        add("Maximum ghost rows per class", maxRows)
        add("Inherited text size", sliderPanel(inheritedTextScale, inheritedTextScaleValue))
        add("Inherited text opacity", sliderPanel(inheritedTextOpacity, inheritedTextOpacityValue))
        add("Inherited text color", colorPanel())
        add("Excluded classes", excludedClasses)
        add("Excluded package prefixes", excludedPackages)

        root.add(collapseGhostRowsByDefault, GridBagConstraints().apply {
            gridx = 1
            gridy = row++
            anchor = GridBagConstraints.WEST
            insets.set(4, 0, 4, 0)
        })
        root.add(showMethods, GridBagConstraints().apply {
            gridx = 1
            gridy = row++
            anchor = GridBagConstraints.WEST
            insets.set(4, 0, 4, 0)
        })
        root.add(showFields, GridBagConstraints().apply {
            gridx = 1
            gridy = row++
            anchor = GridBagConstraints.WEST
            insets.set(4, 0, 4, 0)
        })
        root.add(showInstanceMembers, GridBagConstraints().apply {
            gridx = 1
            gridy = row++
            anchor = GridBagConstraints.WEST
            insets.set(4, 0, 4, 0)
        })
        root.add(showStaticMembers, GridBagConstraints().apply {
            gridx = 1
            gridy = row++
            anchor = GridBagConstraints.WEST
            insets.set(4, 0, 4, 0)
        })
        root.add(JPanel(), GridBagConstraints().apply {
            gridx = 0
            gridy = row
            gridwidth = 2
            weighty = 1.0
            fill = GridBagConstraints.BOTH
        })

        colorButton.addActionListener {
            val color = JColorChooser.showDialog(root, "Inherited member color", selectedColor)
            if (color != null) {
                selectedColor = color
                updateColorButton()
            }
        }
        resetColorButton.addActionListener {
            selectedColor = Color(DEFAULT_INHERITED_COLOR_RGB)
            updateColorButton()
        }
        displayMode.addActionListener {
            updateControlAvailability()
        }
        inheritedTextScale.addChangeListener {
            updateSliderLabels()
        }
        inheritedTextOpacity.addChangeListener {
            updateSliderLabels()
        }

        reset()
        return root
    }

    override fun isModified(): Boolean {
        val state = settings.state
        return displayMode.selectedItem != state.displayMode ||
            showMethods.isSelected != state.showMethods ||
            showFields.isSelected != state.showFields ||
            showInstanceMembers.isSelected != state.showInstanceMembers ||
            showStaticMembers.isSelected != state.showStaticMembers ||
            inheritanceDepth.selectedItem != state.inheritanceDepth ||
            ghostRowStyle.selectedItem != state.ghostRowStyle ||
            (maxRows.value as Int) != state.maxRowsPerClass ||
            inheritedTextScale.value != state.inheritedTextScalePercent ||
            inheritedTextOpacity.value != state.inheritedTextOpacityPercent ||
            collapseGhostRowsByDefault.isSelected != state.collapseGhostRowsByDefault ||
            selectedColor.rgb and 0xFFFFFF != state.inheritedColorRgb ||
            excludedClasses.text != state.excludedClasses ||
            excludedPackages.text != state.excludedPackagePrefixes
    }

    override fun apply() {
        val nextDisplayMode = displayMode.selectedItem as DisplayMode
        settings.update { state ->
            state.displayMode = nextDisplayMode
            state.showMethods = showMethods.isSelected
            state.showFields = showFields.isSelected
            state.showInstanceMembers = showInstanceMembers.isSelected
            state.showStaticMembers = showStaticMembers.isSelected
            state.inheritanceDepth = inheritanceDepth.selectedItem as InheritanceDepth
            state.ghostRowStyle = ghostRowStyle.selectedItem as GhostRowStyle
            state.maxRowsPerClass = maxRows.value as Int
            state.inheritedTextScalePercent = inheritedTextScale.value
            state.inheritedTextOpacityPercent = inheritedTextOpacity.value
            state.collapseGhostRowsByDefault = collapseGhostRowsByDefault.isSelected
            state.inheritedColorRgb = selectedColor.rgb and 0xFFFFFF
            state.excludedClasses = excludedClasses.text
            state.excludedPackagePrefixes = excludedPackages.text
        }
        refreshPluginPresentation()
    }

    override fun reset() {
        val state = settings.state
        displayMode.selectedItem = state.displayMode
        showMethods.isSelected = state.showMethods
        showFields.isSelected = state.showFields
        showInstanceMembers.isSelected = state.showInstanceMembers
        showStaticMembers.isSelected = state.showStaticMembers
        inheritanceDepth.selectedItem = state.inheritanceDepth
        ghostRowStyle.selectedItem = state.ghostRowStyle
        maxRows.value = state.maxRowsPerClass
        inheritedTextScale.value = state.inheritedTextScalePercent
        inheritedTextOpacity.value = state.inheritedTextOpacityPercent
        collapseGhostRowsByDefault.isSelected = state.collapseGhostRowsByDefault
        selectedColor = Color(state.inheritedColorRgb)
        excludedClasses.text = state.excludedClasses
        excludedPackages.text = state.excludedPackagePrefixes
        updateColorButton()
        updateSliderLabels()
        updateControlAvailability()
    }

    override fun disposeUIResources() {
        panel = null
    }

    private fun updateColorButton() {
        colorButton.background = selectedColor
        colorButton.foreground = readableForeground(selectedColor)
        colorButton.text = "#%06X".format(selectedColor.rgb and 0xFFFFFF)
    }

    private fun colorPanel(): JPanel {
        return JPanel(GridBagLayout()).apply {
            border = BorderFactory.createEmptyBorder()
            add(colorButton, GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                weightx = 1.0
                fill = GridBagConstraints.HORIZONTAL
                insets.set(0, 0, 0, 8)
            })
            add(resetColorButton, GridBagConstraints().apply {
                gridx = 1
                gridy = 0
                anchor = GridBagConstraints.EAST
            })
        }
    }

    private fun sliderPanel(slider: JSlider, valueLabel: JLabel): JPanel {
        slider.majorTickSpacing = 20
        slider.minorTickSpacing = 5
        slider.paintTicks = true

        return JPanel(GridBagLayout()).apply {
            border = BorderFactory.createEmptyBorder()
            add(slider, GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                weightx = 1.0
                fill = GridBagConstraints.HORIZONTAL
                insets.set(0, 0, 0, 8)
            })
            add(valueLabel, GridBagConstraints().apply {
                gridx = 1
                gridy = 0
                anchor = GridBagConstraints.EAST
            })
        }
    }

    private fun updateSliderLabels() {
        inheritedTextScaleValue.text = "${inheritedTextScale.value}%"
        inheritedTextOpacityValue.text = "${inheritedTextOpacity.value}%"
    }

    private fun updateControlAvailability() {
        val mode = displayMode.selectedItem as? DisplayMode ?: return
        val canShowGhostRows = mode != DisplayMode.CODE_VISION_ONLY
        ghostRowStyle.isEnabled = canShowGhostRows
        maxRows.isEnabled = canShowGhostRows
        collapseGhostRowsByDefault.isEnabled = mode == DisplayMode.HYBRID
    }

    private fun readableForeground(background: Color): Color {
        val luminance = (0.299 * background.red + 0.587 * background.green + 0.114 * background.blue) / 255
        return if (luminance > 0.55) Color.BLACK else Color.WHITE
    }

    private fun refreshPluginPresentation() {
        for (project in ProjectManager.getInstance().openProjects) {
            if (!project.isDisposed) {
                project.service<InheritanceLensEditorService>().refreshOpenEditors()
            }
        }
    }
}
