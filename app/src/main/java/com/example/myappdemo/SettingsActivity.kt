package com.example.myappdemo

import android.Manifest
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.GridLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.myappdemo.databinding.ActivitySettingsBinding
import com.example.myappdemo.databinding.DialogColorPickerBinding
import com.example.myappdemo.databinding.DialogProfileEditBinding
import com.google.android.material.chip.Chip
import java.util.Calendar
import java.util.UUID

/**
 * 班次设置界面
 *
 * 包含：排班方案管理、当前方案周期编辑、排班对比、班次颜色、夜间模式、天气城市与提醒。
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    private var selectedNightMode = SettingsManager.NIGHT_MODE_SYSTEM
    private var selectedWeatherCityId = WeatherCities.DEFAULT.id
    private var selectedWeatherAlertsEnabled = false

    private var activeProfileId = ""
    private var editingProfileId = ""
    private var loadedCycleText = ""

    private var compareProfiles: List<ShiftProfile> = emptyList()
    private var compareUiReady = false
    private var compareGeneration = 0

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            binding.switchWeatherAlerts.isChecked = false
            selectedWeatherAlertsEnabled = false
            showNotificationPermissionSettingsDialog()
        }
    }

    private val nightModeValues = intArrayOf(
        SettingsManager.NIGHT_MODE_SYSTEM,
        SettingsManager.NIGHT_MODE_LIGHT,
        SettingsManager.NIGHT_MODE_DARK
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ShiftConfig.init(this)

        selectedNightMode = SettingsManager.getNightMode(this)
        selectedWeatherCityId = SettingsManager.getWeatherCityId(this)
        selectedWeatherAlertsEnabled = SettingsManager.areWeatherAlertsEnabled(this)

        loadActiveProfileIntoEditor()
        setupListeners()
        setupNightModeSpinner()
        setupWeatherCitySpinner()
        setupWeatherAlerts()
        rebuildProfileChips()
        setupCompareSection()
        refreshColorChips()
    }

    // ---------------------------------------------------------------------
    // 排班方案
    // ---------------------------------------------------------------------

    private fun updateCyclePreview() {
        val count = parseCycle(binding.editShiftCycle.text.toString()).size
        binding.tvCyclePreview.text = if (count > 0) {
            getString(R.string.setting_cycle_preview_full, count)
        } else {
            getString(R.string.setting_cycle_invalid_error)
        }
    }

    private fun parseCycle(raw: String): List<String> {
        return raw.replace('，', ',')
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun isCycleDirty(): Boolean {
        return binding.editShiftCycle.text.toString().trim() != loadedCycleText.trim()
    }

    private fun loadActiveProfileIntoEditor() {
        val profile = SettingsManager.getActiveProfile(this)
        activeProfileId = profile.id
        editingProfileId = profile.id
        val cycleText = profile.cycle.joinToString(",")
        binding.editShiftCycle.setText(cycleText)
        loadedCycleText = cycleText
        binding.tvEditingProfile.text = getString(R.string.setting_editing_profile, profile.name)
        updateCyclePreview()
    }

    private fun rebuildProfileChips() {
        val group = binding.profileChipGroup
        group.removeAllViews()
        val profiles = SettingsManager.getProfiles(this)
        var activeChipId = View.NO_ID

        profiles.forEach { profile ->
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = "${profile.name} · ${profile.baseLocalDate()}"
                isCheckable = true
                isChecked = false
                setEnsureMinTouchTargetSize(false)
                setOnClickListener { onProfileCardClicked(profile.id) }
                setOnLongClickListener {
                    showProfileManageMenu(profile.id)
                    true
                }
            }
            if (profile.id == activeProfileId) {
                activeChipId = chip.id
            }
            group.addView(chip)
        }

        val addChip = Chip(this).apply {
            text = getString(R.string.add_profile)
            isCheckable = false
            isClickable = true
            setEnsureMinTouchTargetSize(false)
            setOnClickListener { onAddProfileClicked() }
        }
        group.addView(addChip)

        if (activeChipId != View.NO_ID) {
            group.check(activeChipId)
        }
    }

    private fun onProfileCardClicked(profileId: String) {
        if (profileId == activeProfileId) {
            rebuildProfileChips()
            return
        }
        runWithCycleGuard {
            switchActiveProfile(profileId)
        }
    }

    private fun switchActiveProfile(profileId: String) {
        if (!SettingsManager.setActiveProfile(this, profileId)) {
            rebuildProfileChips()
            return
        }
        ShiftConfig.init(this)
        activeProfileId = profileId
        editingProfileId = profileId
        WidgetViewsFactory.updateAllWidgets(this)
        loadActiveProfileIntoEditor()
        rebuildProfileChips()
        refreshColorChips()
    }

    private fun onAddProfileClicked() {
        runWithCycleGuard {
            showProfileDialog(null)
        }
    }

    private fun runWithCycleGuard(action: () -> Unit) {
        if (!isCycleDirty()) {
            action()
            return
        }
        val active = SettingsManager.getActiveProfile(this)
        AlertDialog.Builder(this)
            .setTitle(R.string.profile_switch_unsaved_title)
            .setMessage(getString(R.string.profile_switch_unsaved_message, active.name))
            .setPositiveButton(R.string.save_changes) { _, _ ->
                if (saveCurrentProfileCycle()) {
                    action()
                } else {
                    rebuildProfileChips()
                }
            }
            .setNegativeButton(R.string.discard_changes) { _, _ ->
                // 不保存：把编辑器恢复为当前方案已保存的周期，避免旧脏文本残留
                loadActiveProfileIntoEditor()
                action()
            }
            .setNeutralButton(R.string.cancel) { _, _ ->
                rebuildProfileChips()
            }
            .setOnCancelListener {
                rebuildProfileChips()
            }
            .show()
    }

    private fun saveCurrentProfileCycle(): Boolean {
        val raw = binding.editShiftCycle.text.toString().trim()
        if (raw.isEmpty()) {
            Toast.makeText(this, R.string.setting_cycle_empty_error, Toast.LENGTH_SHORT).show()
            return false
        }
        val cycle = parseCycle(raw)
        if (cycle.isEmpty()) {
            Toast.makeText(this, R.string.setting_cycle_invalid_error, Toast.LENGTH_SHORT).show()
            return false
        }

        val active = SettingsManager.getActiveProfile(this)
        if (active.cycle != cycle) {
            SettingsManager.updateProfile(this, active.copy(cycle = cycle))
            ShiftConfig.init(this)
            WidgetViewsFactory.updateAllWidgets(this)
            refreshColorChips()
            rebuildProfileChips()
        }
        loadedCycleText = raw
        updateCyclePreview()
        return true
    }

    /**
     * profile 为 null 时新增方案；否则编辑该方案（目前仅用于重命名）。
     */
    private fun showProfileDialog(profile: ShiftProfile?) {
        val isAdd = profile == null
        val currentActive = SettingsManager.getActiveProfile(this)
        val initial = profile ?: currentActive

        val dialogBinding = DialogProfileEditBinding.inflate(layoutInflater)
        dialogBinding.editProfileName.setText(initial.name)
        dialogBinding.editProfileName.setSelection(dialogBinding.editProfileName.text?.length ?: 0)

        var chosenYear = initial.baseYear
        var chosenMonth = initial.baseMonth
        var chosenDay = initial.baseDay

        fun renderBaseDate() {
            dialogBinding.btnProfileBaseDate.text = getString(
                R.string.date_format_full,
                chosenYear,
                chosenMonth + 1,
                chosenDay
            )
        }

        if (isAdd) {
            dialogBinding.profileBaseDateContainer.visibility = View.VISIBLE
            dialogBinding.tvProfileDialogNote.visibility = View.VISIBLE
            dialogBinding.btnProfileBaseDate.text = getString(
                R.string.date_format_full,
                chosenYear,
                chosenMonth + 1,
                chosenDay
            )
            dialogBinding.btnProfileBaseDate.setOnClickListener {
                DatePickerDialog(
                    this,
                    { _, year, month, dayOfMonth ->
                        chosenYear = year
                        chosenMonth = month
                        chosenDay = dayOfMonth
                        renderBaseDate()
                    },
                    chosenYear,
                    chosenMonth,
                    chosenDay
                ).show()
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (isAdd) R.string.profile_add_title else R.string.profile_rename_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.confirm, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = dialogBinding.editProfileName.text.toString().trim()
                if (name.isEmpty()) {
                    dialogBinding.editProfileName.error = getString(R.string.profile_name_empty)
                    return@setOnClickListener
                }
                val duplicate = SettingsManager.getProfiles(this).any {
                    it.id != profile?.id && it.name == name
                }
                if (duplicate) {
                    dialogBinding.editProfileName.error = getString(R.string.profile_name_duplicate)
                    return@setOnClickListener
                }

                if (isAdd) {
                    val newProfile = ShiftProfile(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        cycle = currentActive.cycle,
                        baseYear = chosenYear,
                        baseMonth = chosenMonth,
                        baseDay = chosenDay
                    )
                    if (SettingsManager.addProfile(this, newProfile)) {
                        SettingsManager.setActiveProfile(this, newProfile.id)
                        ShiftConfig.init(this)
                        WidgetViewsFactory.updateAllWidgets(this)
                        activeProfileId = newProfile.id
                        loadActiveProfileIntoEditor()
                        rebuildProfileChips()
                        refreshColorChips()
                        setupCompareSection()
                        Toast.makeText(
                            this,
                            getString(R.string.profile_added, name),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    val existing = profile ?: return@setOnClickListener
                    if (SettingsManager.updateProfile(this, existing.copy(name = name))) {
                        ShiftConfig.init(this)
                        WidgetViewsFactory.updateAllWidgets(this)
                        rebuildProfileChips()
                        setupCompareSection()
                        if (existing.id == activeProfileId) {
                            binding.tvEditingProfile.text =
                                getString(R.string.setting_editing_profile, name)
                        }
                        Toast.makeText(this, R.string.profile_renamed, Toast.LENGTH_SHORT).show()
                    }
                }
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showProfileManageMenu(profileId: String) {
        val profile = SettingsManager.getProfiles(this).firstOrNull { it.id == profileId } ?: return
        val items = arrayOf(
            getString(R.string.profile_action_base_date),
            getString(R.string.profile_action_rename),
            getString(R.string.profile_action_delete)
        )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.profile_manage_title, profile.name))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showProfileBaseDatePicker(profile)
                    1 -> showProfileDialog(profile)
                    2 -> {
                        if (profile.id == activeProfileId) {
                            runWithCycleGuard { confirmDeleteProfile(profile) }
                        } else {
                            confirmDeleteProfile(profile)
                        }
                    }
                }
            }
            .show()
    }

    private fun showProfileBaseDatePicker(profile: ShiftProfile) {
        DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                val updated = profile.copy(
                    baseYear = year,
                    baseMonth = month,
                    baseDay = dayOfMonth
                )
                if (SettingsManager.updateProfile(this, updated)) {
                    ShiftConfig.init(this)
                    WidgetViewsFactory.updateAllWidgets(this)
                    rebuildProfileChips()
                    Toast.makeText(this, R.string.profile_base_date_updated, Toast.LENGTH_SHORT)
                        .show()
                }
            },
            profile.baseYear,
            profile.baseMonth,
            profile.baseDay
        ).show()
    }

    private fun confirmDeleteProfile(profile: ShiftProfile) {
        if (SettingsManager.getProfiles(this).size <= 1) {
            Toast.makeText(this, R.string.profile_delete_last, Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.profile_delete_title)
            .setMessage(getString(R.string.profile_delete_message, profile.name))
            .setPositiveButton(R.string.profile_action_delete) { _, _ ->
                deleteProfile(profile)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun deleteProfile(profile: ShiftProfile) {
        if (!SettingsManager.deleteProfile(this, profile.id)) {
            Toast.makeText(this, R.string.profile_delete_last, Toast.LENGTH_SHORT).show()
            return
        }
        ShiftConfig.init(this)
        activeProfileId = SettingsManager.getActiveProfile(this).id
        if (editingProfileId != activeProfileId) {
            loadActiveProfileIntoEditor()
        }
        rebuildProfileChips()
        refreshColorChips()
        setupCompareSection()
        WidgetViewsFactory.updateAllWidgets(this)
        Toast.makeText(this, R.string.profile_deleted, Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------------
    // 排班对比
    // ---------------------------------------------------------------------

    private fun setupCompareSection() {
        compareUiReady = false
        val generation = ++compareGeneration

        val profiles = SettingsManager.getProfiles(this)
        compareProfiles = profiles
        val state = SettingsManager.getCompareState(this)
        val hasTwo = profiles.size >= 2

        binding.switchCompare.setOnCheckedChangeListener(null)
        binding.spinnerCompareA.onItemSelectedListener = null
        binding.spinnerCompareB.onItemSelectedListener = null

        binding.switchCompare.isEnabled = hasTwo
        binding.compareSelectors.visibility = if (hasTwo) View.VISIBLE else View.GONE
        binding.tvCompareUnavailable.visibility = if (hasTwo) View.GONE else View.VISIBLE

        val names = profiles.map { it.name }
        val adapterA = ArrayAdapter(this, android.R.layout.simple_spinner_item, names).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val adapterB = ArrayAdapter(this, android.R.layout.simple_spinner_item, names).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.spinnerCompareA.adapter = adapterA
        binding.spinnerCompareB.adapter = adapterB
        binding.spinnerCompareA.isEnabled = hasTwo
        binding.spinnerCompareB.isEnabled = hasTwo

        val indexA = profiles.indexOfFirst { it.id == state.aId }.coerceAtLeast(0)
        val indexB = profiles.indexOfFirst { it.id == state.bId }.coerceAtLeast(0)
        binding.spinnerCompareA.setSelection(indexA, false)
        binding.spinnerCompareB.setSelection(indexB, false)
        binding.switchCompare.isChecked = state.enabled && hasTwo

        binding.switchCompare.setOnCheckedChangeListener { _, checked ->
            onCompareSwitchChanged(checked)
        }
        binding.spinnerCompareA.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                onCompareSelectionChanged(isA = true, position = position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        binding.spinnerCompareB.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                onCompareSelectionChanged(isA = false, position = position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.root.post {
            if (generation == compareGeneration) {
                compareUiReady = true
            }
        }
    }

    private fun onCompareSwitchChanged(checked: Boolean) {
        if (!compareUiReady) return
        if (checked && compareProfiles.size < 2) return
        val state = SettingsManager.getCompareState(this)
        SettingsManager.saveCompareState(this, checked, state.aId, state.bId)
        ShiftConfig.init(this)
        WidgetViewsFactory.updateAllWidgets(this)
    }

    private fun onCompareSelectionChanged(isA: Boolean, position: Int) {
        if (!compareUiReady) return
        val chosen = compareProfiles.getOrNull(position) ?: return
        val state = SettingsManager.getCompareState(this)
        val otherId = if (isA) state.bId else state.aId
        if (chosen.id == otherId) {
            Toast.makeText(this, R.string.setting_compare_same, Toast.LENGTH_SHORT).show()
            setupCompareSection()
            return
        }
        SettingsManager.saveCompareState(
            this,
            state.enabled,
            if (isA) chosen.id else state.aId,
            if (isA) state.bId else chosen.id
        )
        ShiftConfig.init(this)
        WidgetViewsFactory.updateAllWidgets(this)
    }

    // ---------------------------------------------------------------------
    // 班次颜色（全局，按班次名保存）
    // ---------------------------------------------------------------------

    private fun refreshColorChips() {
        val names = LinkedHashSet<String>()
        names.addAll(ShiftPalette.BASE_SHIFT_NAMES)
        SettingsManager.getProfiles(this).forEach { names.addAll(it.cycle) }
        names.addAll(SettingsManager.getShiftColors(this).keys)

        val group = binding.colorChipGroup
        group.removeAllViews()
        names.forEach { name ->
            val color = ShiftConfig.getShiftColor(name)
            val chip = Chip(this).apply {
                text = name
                isCheckable = false
                isClickable = true
                setEnsureMinTouchTargetSize(false)
                setTextColor(ShiftPalette.contrastTextColor(color))
                chipBackgroundColor = ColorStateList.valueOf(color)
                chipStrokeWidth = 0f
                setOnClickListener { showColorDialog(name) }
            }
            group.addView(chip)
        }
    }

    private fun showColorDialog(name: String) {
        val currentColor = ShiftConfig.getShiftColor(name)
        val dialogBinding = DialogColorPickerBinding.inflate(layoutInflater)
        val preview = dialogBinding.tvColorPreview

        fun renderPreview(color: Int) {
            preview.setBackgroundColor(color)
            preview.setTextColor(ShiftPalette.contrastTextColor(color))
            preview.text = ShiftPalette.toHexColor(color)
        }

        renderPreview(currentColor)

        val swatchSize = (36 * resources.displayMetrics.density).toInt()
        val swatchMargin = (3 * resources.displayMetrics.density).toInt()
        ShiftPalette.PRESET_COLORS.forEach { preset ->
            val hex = ShiftPalette.toHexColor(preset)
            val swatch = View(this).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = swatchSize
                    height = swatchSize
                    setMargins(swatchMargin, swatchMargin, swatchMargin, swatchMargin)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 6 * resources.displayMetrics.density
                    setColor(preset)
                }
                contentDescription = hex
                setOnClickListener {
                    dialogBinding.editColorHex.setText(hex)
                    dialogBinding.editColorHex.setSelection(hex.length)
                }
            }
            dialogBinding.colorPaletteGrid.addView(swatch)
        }

        dialogBinding.editColorHex.setText(ShiftPalette.toHexColor(currentColor))
        dialogBinding.editColorHex.setSelection(dialogBinding.editColorHex.text?.length ?: 0)
        dialogBinding.editColorHex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val parsed = ShiftPalette.parseHexColor(s?.toString() ?: "") ?: return
                renderPreview(parsed)
            }
        })

        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.color_dialog_title, name))
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.confirm, null)
            .setNeutralButton(R.string.color_dialog_reset, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val parsed = ShiftPalette.parseHexColor(
                    dialogBinding.editColorHex.text?.toString() ?: ""
                )
                if (parsed == null) {
                    dialogBinding.editColorHex.error =
                        getString(R.string.color_dialog_hex_invalid)
                    return@setOnClickListener
                }
                SettingsManager.saveShiftColor(this, name, parsed)
                ShiftConfig.init(this)
                WidgetViewsFactory.updateAllWidgets(this)
                refreshColorChips()
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                SettingsManager.removeShiftColor(this, name)
                ShiftConfig.init(this)
                WidgetViewsFactory.updateAllWidgets(this)
                refreshColorChips()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun confirmResetAllColors() {
        AlertDialog.Builder(this)
            .setTitle(R.string.color_reset_all_title)
            .setMessage(R.string.color_reset_all_message)
            .setPositiveButton(R.string.confirm) { _, _ ->
                SettingsManager.clearShiftColors(this)
                ShiftConfig.init(this)
                WidgetViewsFactory.updateAllWidgets(this)
                refreshColorChips()
                Toast.makeText(this, R.string.color_reset_done, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------------------------------------------------------------
    // 夜间模式 / 天气
    // ---------------------------------------------------------------------

    private fun setupNightModeSpinner() {
        val nightModeLabels = resources.getStringArray(R.array.night_mode_options)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, nightModeLabels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerNightMode.adapter = adapter

        val selectedIndex = nightModeValues.indexOf(selectedNightMode).coerceAtLeast(0)
        binding.spinnerNightMode.setSelection(selectedIndex)

        binding.spinnerNightMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedNightMode = nightModeValues[position]
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupWeatherCitySpinner() {
        val savedCity = WeatherCities.findById(selectedWeatherCityId)
        val provinces = WeatherCities.PROVINCES
        val provinceAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            provinces
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.spinnerWeatherProvince.adapter = provinceAdapter
        binding.spinnerWeatherProvince.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val province = provinces[position]
                val preferredCityId = if (province == savedCity.province) savedCity.id else null
                updateWeatherCitySpinner(province, preferredCityId)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        val provinceIndex = provinces.indexOf(savedCity.province).coerceAtLeast(0)
        binding.spinnerWeatherProvince.setSelection(provinceIndex)
    }

    private fun updateWeatherCitySpinner(province: String, preferredCityId: String?) {
        val cities = WeatherCities.citiesForProvince(province)
        val cityAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            cities.map { it.name }
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.spinnerWeatherCity.adapter = cityAdapter
        binding.spinnerWeatherCity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedWeatherCityId = cities[position].id
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        val selectedIndex = cities.indexOfFirst { it.id == preferredCityId }.coerceAtLeast(0)
        binding.spinnerWeatherCity.setSelection(selectedIndex)
        selectedWeatherCityId = cities[selectedIndex].id
    }

    private fun setupWeatherAlerts() {
        binding.switchWeatherAlerts.isChecked = selectedWeatherAlertsEnabled
        binding.switchWeatherAlerts.setOnCheckedChangeListener { _, checked ->
            if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !WeatherAlertNotifier.hasPermission(this)
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            selectedWeatherAlertsEnabled = checked
        }
    }

    private fun showNotificationPermissionSettingsDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.weather_notification_permission_title)
            .setMessage(R.string.weather_notification_permission_message)
            .setPositiveButton(R.string.weather_notification_permission_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                })
            }
            .setNegativeButton(R.string.weather_notification_permission_cancel, null)
            .show()
    }

    // ---------------------------------------------------------------------
    // 监听与保存
    // ---------------------------------------------------------------------

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.editShiftCycle.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                updateCyclePreview()
            }
        })

        binding.btnResetColors.setOnClickListener { confirmResetAllColors() }
        binding.btnSave.setOnClickListener { saveSettings() }
    }

    private fun saveSettings() {
        if (!saveCurrentProfileCycle()) {
            return
        }

        SettingsManager.saveWeatherCityId(this, selectedWeatherCityId)
        val alertsCanBeEnabled = selectedWeatherAlertsEnabled && WeatherAlertNotifier.hasPermission(this)
        SettingsManager.saveWeatherAlertsEnabled(this, alertsCanBeEnabled)
        if (selectedWeatherAlertsEnabled && !alertsCanBeEnabled) {
            showNotificationPermissionSettingsDialog()
        }

        val previousNightMode = SettingsManager.getNightMode(this)
        SettingsManager.saveNightMode(this, selectedNightMode)
        if (previousNightMode != selectedNightMode) {
            ThemeHelper.applyMode(selectedNightMode)
        }

        ShiftConfig.init(this)
        WidgetViewsFactory.updateAllWidgets(this)
        WeatherUpdateJobService.ensurePeriodic(this)
        WeatherUpdateJobService.scheduleImmediate(this)

        Toast.makeText(this, getString(R.string.setting_save_success), Toast.LENGTH_SHORT).show()
        finish()
    }
}
