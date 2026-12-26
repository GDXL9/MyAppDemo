package com.example.myappdemo

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Calendar

/**
 * 设置持久化管理（SharedPreferences）
 *
 * 1.3 及以前只有一套「班次周期 + 基准日期」。升级后改为多份 ShiftProfile，
 * 旧 key 只在新字段不存在时用于迁移，之后不再读写。
 */
object SettingsManager {

    private const val PREFS_NAME = "shift_settings"

    // Keys
    private const val KEY_SHIFT_CYCLE = "shift_cycle"            // 旧版，仅迁移
    private const val KEY_BASE_YEAR = "base_year"                // 旧版，仅迁移
    private const val KEY_BASE_MONTH = "base_month"              // 旧版，仅迁移
    private const val KEY_BASE_DAY = "base_day"                  // 旧版，仅迁移
    private const val KEY_NIGHT_MODE = "night_mode"
    private const val KEY_WEATHER_CITY_ID = "weather_city_id"
    private const val KEY_WEATHER_ALERTS_ENABLED = "weather_alerts_enabled"

    private const val KEY_PROFILES = "shift_profiles"
    private const val KEY_ACTIVE_PROFILE_ID = "active_profile_id"
    private const val KEY_COMPARE_ENABLED = "compare_enabled"
    private const val KEY_COMPARE_A_ID = "compare_a_id"
    private const val KEY_COMPARE_B_ID = "compare_b_id"
    private const val KEY_SHIFT_COLORS = "shift_colors"

    // 夜间模式值
    const val NIGHT_MODE_SYSTEM = 0   // 跟随系统
    const val NIGHT_MODE_LIGHT = 1    // 强制明亮
    const val NIGHT_MODE_DARK = 2     // 强制黑暗

    private const val DEFAULT_CYCLE = "白,夜,休,白,夜,休,休,休"
    private const val DEFAULT_YEAR = 2026
    private const val DEFAULT_MONTH = Calendar.APRIL   // 0-based
    private const val DEFAULT_DAY = 25
    private const val LEGACY_PROFILE_ID = "legacy_profile"
    private const val LEGACY_PROFILE_NAME = "四班"

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    // ---------------------------------------------------------------------
    // 排班方案
    // ---------------------------------------------------------------------

    private fun parseCycleText(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun defaultCycle(): List<String> {
        return parseCycleText(DEFAULT_CYCLE).ifEmpty { listOf("白", "夜", "休") }
    }

    /** 用旧版字段拼出迁移前的唯一方案（无旧字段时就是默认方案） */
    private fun buildLegacyProfile(prefs: SharedPreferences): ShiftProfile {
        val cycle = parseCycleText(
            prefs.getString(KEY_SHIFT_CYCLE, DEFAULT_CYCLE) ?: DEFAULT_CYCLE
        ).ifEmpty { defaultCycle() }
        return ShiftProfile(
            id = LEGACY_PROFILE_ID,
            name = LEGACY_PROFILE_NAME,
            cycle = cycle,
            baseYear = prefs.getInt(KEY_BASE_YEAR, DEFAULT_YEAR),
            baseMonth = prefs.getInt(KEY_BASE_MONTH, DEFAULT_MONTH),
            baseDay = prefs.getInt(KEY_BASE_DAY, DEFAULT_DAY)
        )
    }

    private fun profilesToJson(profiles: List<ShiftProfile>): String {
        val array = JSONArray()
        for (profile in profiles) {
            val item = JSONObject()
            item.put("id", profile.id)
            item.put("name", profile.name)
            item.put("cycle", JSONArray(profile.cycle))
            item.put("baseYear", profile.baseYear)
            item.put("baseMonth", profile.baseMonth)
            item.put("baseDay", profile.baseDay)
            array.put(item)
        }
        return array.toString()
    }

    private fun parseProfiles(raw: String?): List<ShiftProfile>? {
        if (raw.isNullOrBlank()) return null
        return try {
            val array = JSONArray(raw)
            val result = ArrayList<ShiftProfile>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val name = item.optString("name").trim()
                val cycleArray = item.optJSONArray("cycle")
                val cycle = ArrayList<String>()
                if (cycleArray != null) {
                    for (j in 0 until cycleArray.length()) {
                        val value = cycleArray.optString(j).trim()
                        if (value.isNotEmpty()) cycle.add(value)
                    }
                }
                val year = item.optInt("baseYear", -1)
                val month = item.optInt("baseMonth", -1)
                val day = item.optInt("baseDay", -1)
                if (id.isEmpty() || name.isEmpty() || cycle.isEmpty()) continue
                if (month !in 0..11 || day !in 1..31) continue
                val validDate = runCatching { LocalDate.of(year, month + 1, day) }.isSuccess
                if (!validDate) continue
                result.add(ShiftProfile(id, name, cycle, year, month, day))
            }
            result.distinctBy { it.id }.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeProfiles(prefs: SharedPreferences, profiles: List<ShiftProfile>) {
        prefs.edit().putString(KEY_PROFILES, profilesToJson(profiles)).apply()
    }

    /**
     * 读取所有方案。首次读取时把旧版单一配置迁移为一份名为「四班」的方案；
     * 数据损坏时也回退到旧字段/默认值，保证界面始终有至少一份可用方案。
     */
    fun getProfiles(context: Context): List<ShiftProfile> {
        val prefs = getPrefs(context)
        val parsed = parseProfiles(prefs.getString(KEY_PROFILES, null))
        if (!parsed.isNullOrEmpty()) return parsed

        val legacy = listOf(buildLegacyProfile(prefs))
        prefs.edit()
            .putString(KEY_PROFILES, profilesToJson(legacy))
            .putString(KEY_ACTIVE_PROFILE_ID, legacy[0].id)
            .apply()
        return legacy
    }

    fun getActiveProfile(context: Context): ShiftProfile {
        val profiles = getProfiles(context)
        val id = getPrefs(context).getString(KEY_ACTIVE_PROFILE_ID, null)
        return profiles.firstOrNull { it.id == id } ?: profiles.first()
    }

    fun setActiveProfile(context: Context, profileId: String): Boolean {
        val profiles = getProfiles(context)
        if (profiles.none { it.id == profileId }) return false
        getPrefs(context).edit().putString(KEY_ACTIVE_PROFILE_ID, profileId).apply()
        return true
    }

    /** 更新方案的名称、周期或基准日期 */
    fun updateProfile(context: Context, profile: ShiftProfile): Boolean {
        val profiles = getProfiles(context)
        if (profiles.none { it.id == profile.id }) return false
        writeProfiles(
            getPrefs(context),
            profiles.map { if (it.id == profile.id) profile else it }
        )
        return true
    }

    fun addProfile(context: Context, profile: ShiftProfile): Boolean {
        val profiles = getProfiles(context)
        if (profiles.any { it.id == profile.id }) return false
        writeProfiles(getPrefs(context), profiles + profile)
        return true
    }

    /**
     * 删除一份方案。只剩最后一份时拒绝并返回 false；
     * 删除当前方案时自动切到剩余的第一份，并修正非法的对比引用。
     */
    fun deleteProfile(context: Context, profileId: String): Boolean {
        val prefs = getPrefs(context)
        val profiles = getProfiles(context)
        if (profiles.size <= 1 || profiles.none { it.id == profileId }) return false
        val remaining = profiles.filterNot { it.id == profileId }

        val activeId = prefs.getString(KEY_ACTIVE_PROFILE_ID, null)
            ?.takeIf { id -> remaining.any { it.id == id } }
            ?: remaining.first().id
        val compare = normalizeCompare(
            remaining,
            prefs.getBoolean(KEY_COMPARE_ENABLED, false),
            prefs.getString(KEY_COMPARE_A_ID, null),
            prefs.getString(KEY_COMPARE_B_ID, null)
        )
        prefs.edit()
            .putString(KEY_PROFILES, profilesToJson(remaining))
            .putString(KEY_ACTIVE_PROFILE_ID, activeId)
            .putBoolean(KEY_COMPARE_ENABLED, compare.enabled)
            .putString(KEY_COMPARE_A_ID, compare.aId ?: "")
            .putString(KEY_COMPARE_B_ID, compare.bId ?: "")
            .apply()
        return true
    }

    // ---------------------------------------------------------------------
    // 方案对比
    // ---------------------------------------------------------------------

    private fun normalizeCompare(
        profiles: List<ShiftProfile>,
        enabled: Boolean,
        aId: String?,
        bId: String?
    ): CompareState {
        val a = aId?.takeIf { id -> profiles.any { it.id == id } }
            ?: profiles.firstOrNull()?.id
        val b = bId?.takeIf { id -> id != a && profiles.any { it.id == id } }
            ?: profiles.firstOrNull { it.id != a }?.id
        val valid = a != null && b != null && a != b
        return CompareState(enabled = enabled && valid, aId = a, bId = b)
    }

    fun getCompareState(context: Context): CompareState {
        val prefs = getPrefs(context)
        return normalizeCompare(
            getProfiles(context),
            prefs.getBoolean(KEY_COMPARE_ENABLED, false),
            prefs.getString(KEY_COMPARE_A_ID, null),
            prefs.getString(KEY_COMPARE_B_ID, null)
        )
    }

    /**
     * 保存对比开关和 A/B 选择。不足两份或 A==B 时自动存为关闭。
     */
    fun saveCompareState(context: Context, enabled: Boolean, aId: String?, bId: String?) {
        val compare = normalizeCompare(getProfiles(context), enabled, aId, bId)
        getPrefs(context).edit()
            .putBoolean(KEY_COMPARE_ENABLED, compare.enabled)
            .putString(KEY_COMPARE_A_ID, compare.aId ?: "")
            .putString(KEY_COMPARE_B_ID, compare.bId ?: "")
            .apply()
    }

    // ---------------------------------------------------------------------
    // 全局班次颜色（按班次名保存，所有方案共用）
    // ---------------------------------------------------------------------

    fun getBaseShiftColor(context: Context, shiftName: String): Int? {
        val resId = when (shiftName) {
            ShiftPalette.SHIFT_DAY -> R.color.bg_shift_day
            ShiftPalette.SHIFT_NIGHT -> R.color.bg_shift_night
            ShiftPalette.SHIFT_REST -> R.color.bg_shift_rest
            else -> null
        } ?: return null
        return ContextCompat.getColor(context, resId)
    }

    fun getShiftColors(context: Context): Map<String, Int> {
        val raw = getPrefs(context).getString(KEY_SHIFT_COLORS, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optLong(key, Long.MIN_VALUE)
                if (value != Long.MIN_VALUE) result[key] = value.toInt()
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun writeShiftColors(context: Context, colors: Map<String, Int>) {
        val obj = JSONObject()
        for ((name, color) in colors) obj.put(name, color)
        getPrefs(context).edit().putString(KEY_SHIFT_COLORS, obj.toString()).apply()
    }

    fun saveShiftColor(context: Context, shiftName: String, color: Int) {
        val colors = LinkedHashMap(getShiftColors(context))
        colors[shiftName] = color
        writeShiftColors(context, colors)
    }

    /** 移除某个班次的自定义颜色，让它回到默认/自动分配 */
    fun removeShiftColor(context: Context, shiftName: String) {
        val colors = LinkedHashMap(getShiftColors(context))
        if (colors.remove(shiftName) != null) writeShiftColors(context, colors)
    }

    fun clearShiftColors(context: Context) {
        getPrefs(context).edit().remove(KEY_SHIFT_COLORS).apply()
    }

    /**
     * 保证周期里出现过的每个自定义班次都有颜色：
     * 「白/夜/休」用主题默认色，其他名字从色板中挑一个尚未使用的颜色并持久化。
     */
    fun ensureAutomaticColors(context: Context) {
        val profiles = getProfiles(context)
        val overrides = LinkedHashMap(getShiftColors(context))
        val names = LinkedHashSet<String>()
        names.addAll(ShiftPalette.BASE_SHIFT_NAMES)
        for (profile in profiles) names.addAll(profile.cycle)
        names.addAll(overrides.keys)

        val used = LinkedHashSet<Int>()
        for (base in ShiftPalette.BASE_SHIFT_NAMES) {
            getBaseShiftColor(context, base)?.let { used.add(it) }
        }
        used.addAll(overrides.values)

        var changed = false
        for (name in names) {
            if (name in ShiftPalette.BASE_SHIFT_NAMES) continue
            if (overrides.containsKey(name)) continue
            val color = ShiftPalette.nextUnusedColor(used)
            overrides[name] = color
            used.add(color)
            changed = true
        }
        if (changed) writeShiftColors(context, overrides)
    }

    // ---------------------------------------------------------------------
    // 夜间模式
    // ---------------------------------------------------------------------

    fun getNightMode(context: Context): Int =
        getPrefs(context).getInt(KEY_NIGHT_MODE, NIGHT_MODE_SYSTEM)

    fun saveNightMode(context: Context, mode: Int) {
        getPrefs(context).edit().putInt(KEY_NIGHT_MODE, mode).apply()
    }

    // ---------------------------------------------------------------------
    // 天气城市
    // ---------------------------------------------------------------------

    fun getWeatherCityId(context: Context): String =
        getPrefs(context).getString(KEY_WEATHER_CITY_ID, WeatherCities.DEFAULT.id)
            ?: WeatherCities.DEFAULT.id

    fun saveWeatherCityId(context: Context, cityId: String) {
        getPrefs(context).edit().putString(KEY_WEATHER_CITY_ID, cityId).apply()
    }

    fun areWeatherAlertsEnabled(context: Context): Boolean =
        getPrefs(context).getBoolean(KEY_WEATHER_ALERTS_ENABLED, false)

    fun saveWeatherAlertsEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_WEATHER_ALERTS_ENABLED, enabled).apply()
    }
}
