package com.example.myappdemo

import android.content.Context
import java.time.LocalDate
import java.util.Calendar

/**
 * 当前生效的排班配置（方案、对比、全局颜色），从 SettingsManager 动态读取，
 * 主界面、设置页和小组件共用。
 */
object ShiftConfig {

    private val DEFAULT_PROFILE = ShiftProfile(
        id = "default",
        name = "四班",
        cycle = listOf("白", "夜", "休", "白", "夜", "休", "休", "休"),
        baseYear = 2026,
        baseMonth = Calendar.APRIL,
        baseDay = 25
    )

    private var profiles: List<ShiftProfile> = listOf(DEFAULT_PROFILE)
    private var activeProfile: ShiftProfile = DEFAULT_PROFILE
    private var compareState: CompareState = CompareState(false, null, null)
    private var shiftColors: Map<String, Int> = emptyMap()

    /**
     * 初始化配置（应用启动或设置变更时调用）
     */
    fun init(context: Context) {
        // 新出现在周期里的班次自动获得一个未被占用的颜色
        SettingsManager.ensureAutomaticColors(context)
        profiles = SettingsManager.getProfiles(context)
        activeProfile = SettingsManager.getActiveProfile(context)
        compareState = SettingsManager.getCompareState(context)

        val overrides = SettingsManager.getShiftColors(context)
        val names = LinkedHashSet<String>()
        names.addAll(ShiftPalette.BASE_SHIFT_NAMES)
        for (profile in profiles) names.addAll(profile.cycle)
        names.addAll(overrides.keys)

        val resolved = LinkedHashMap<String, Int>()
        for (name in names) {
            val color = overrides[name]
                ?: SettingsManager.getBaseShiftColor(context, name)
                ?: ShiftPalette.nextUnusedColor(resolved.values)
            resolved[name] = color
        }
        shiftColors = resolved
    }

    fun getProfiles(): List<ShiftProfile> = profiles

    fun getActiveProfile(): ShiftProfile = activeProfile

    fun getCycle(): Array<String> = activeProfile.cycle.toTypedArray()

    fun getBaseCalendar(): Calendar = activeProfile.baseCalendar()

    /** 当前生效方案在某天的班次 */
    fun getShiftForDate(date: Calendar): String = getShiftForDate(date, activeProfile)

    /** 指定方案在某天的班次 */
    fun getShiftForDate(date: Calendar, profile: ShiftProfile): String {
        val targetDate = LocalDate.of(
            date.get(Calendar.YEAR),
            date.get(Calendar.MONTH) + 1,
            date.get(Calendar.DAY_OF_MONTH)
        )
        return ShiftCalculator.getShiftForDate(
            targetDate,
            profile.baseLocalDate(),
            profile.cycle
        )
    }

    /**
     * 对比开启且数据合法时返回 (A, B) 两份方案；否则返回 null。
     * A 是日历格左侧颜色，B 是右侧颜色。
     */
    fun getCompareProfiles(): Pair<ShiftProfile, ShiftProfile>? {
        if (!compareState.enabled) return null
        val first = profiles.firstOrNull { it.id == compareState.aId } ?: return null
        val second = profiles.firstOrNull { it.id == compareState.bId } ?: return null
        if (first.id == second.id) return null
        return first to second
    }

    /** 全局班次颜色（按班次名保存，所有方案共用） */
    fun getShiftColor(shiftName: String): Int {
        return shiftColors[shiftName] ?: ShiftPalette.PRESET_COLORS.first()
    }
}
