package com.example.myappdemo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.view.View
import android.widget.RemoteViews
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.util.Calendar

/**
 * 统一构建小组件 RemoteViews，避免代码重复
 */
object WidgetViewsFactory {

    private val dayNames = arrayOf("一", "二", "三", "四", "五", "六", "日")

    /**
     * 检测当前应用是否处于夜间模式（优先使用 AppCompatDelegate 设置，其次跟随系统）
     */
    private fun isNightMode(context: Context): Boolean {
        return when (AppCompatDelegate.getDefaultNightMode()) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> {
                (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    /**
     * 根据当前主题获取默认文字颜色
     */
    private fun getWidgetTextColor(context: Context): Int {
        return if (isNightMode(context)) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }

    /**
     * 根据当前主题获取日期范围文字颜色
     */
    private fun getWidgetDateRangeColor(context: Context): Int {
        return if (isNightMode(context)) 0xFFB0BEC5.toInt() else 0xFF424242.toInt()
    }

    /**
     * 构建标准小组件（带日期范围标题）的 RemoteViews。
     *
     * 对比开启时每个日期用左右两半的班次色描边框显示 A/B 两份排版；
     * 对比关闭时显示当前方案的单色描边框。颜色使用全局班次配色。
     */
    fun createShiftWidgetViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_week_shift)
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val firstDay = DateUtils.getFirstDayOfWeek(today)

        val nameIds = intArrayOf(
            R.id.day1Name, R.id.day2Name, R.id.day3Name, R.id.day4Name,
            R.id.day5Name, R.id.day6Name, R.id.day7Name
        )
        val dateIds = intArrayOf(
            R.id.day1Date, R.id.day2Date, R.id.day3Date, R.id.day4Date,
            R.id.day5Date, R.id.day6Date, R.id.day7Date
        )
        val weatherIds = intArrayOf(
            R.id.day1Weather, R.id.day2Weather, R.id.day3Weather, R.id.day4Weather,
            R.id.day5Weather, R.id.day6Weather, R.id.day7Weather
        )
        // 对比关闭时使用的单份班次文字
        val shiftIds = intArrayOf(
            R.id.day1Shift, R.id.day2Shift, R.id.day3Shift, R.id.day4Shift,
            R.id.day5Shift, R.id.day6Shift, R.id.day7Shift
        )
        // 普通模式的单色圆角描边框
        val shiftBoxIds = intArrayOf(
            R.id.day1ShiftBox, R.id.day2ShiftBox, R.id.day3ShiftBox, R.id.day4ShiftBox,
            R.id.day5ShiftBox, R.id.day6ShiftBox, R.id.day7ShiftBox
        )
        val outlineIds = intArrayOf(
            R.id.day1ShiftOutline, R.id.day2ShiftOutline, R.id.day3ShiftOutline, R.id.day4ShiftOutline,
            R.id.day5ShiftOutline, R.id.day6ShiftOutline, R.id.day7ShiftOutline
        )
        // 对比开启时使用的双色班次行
        val splitRowIds = intArrayOf(
            R.id.day1ShiftSplit, R.id.day2ShiftSplit, R.id.day3ShiftSplit, R.id.day4ShiftSplit,
            R.id.day5ShiftSplit, R.id.day6ShiftSplit, R.id.day7ShiftSplit
        )
        val shiftAIds = intArrayOf(
            R.id.day1ShiftA, R.id.day2ShiftA, R.id.day3ShiftA, R.id.day4ShiftA,
            R.id.day5ShiftA, R.id.day6ShiftA, R.id.day7ShiftA
        )
        val shiftBIds = intArrayOf(
            R.id.day1ShiftB, R.id.day2ShiftB, R.id.day3ShiftB, R.id.day4ShiftB,
            R.id.day5ShiftB, R.id.day6ShiftB, R.id.day7ShiftB
        )
        val outlineAIds = intArrayOf(
            R.id.day1ShiftOutlineA, R.id.day2ShiftOutlineA, R.id.day3ShiftOutlineA, R.id.day4ShiftOutlineA,
            R.id.day5ShiftOutlineA, R.id.day6ShiftOutlineA, R.id.day7ShiftOutlineA
        )
        val outlineBIds = intArrayOf(
            R.id.day1ShiftOutlineB, R.id.day2ShiftOutlineB, R.id.day3ShiftOutlineB, R.id.day4ShiftOutlineB,
            R.id.day5ShiftOutlineB, R.id.day6ShiftOutlineB, R.id.day7ShiftOutlineB
        )

        val city = WeatherCities.findById(SettingsManager.getWeatherCityId(context))
        val dailyForecasts = WeatherRepository.getCachedDailyForecasts(context, city)
        val defaultTextColor = getWidgetTextColor(context)
        val highlightColor = ContextCompat.getColor(context, R.color.highlight_today)
        val compareProfiles = ShiftConfig.getCompareProfiles()

        for (i in 0..6) {
            val current = Calendar.getInstance().apply {
                timeInMillis = firstDay.timeInMillis
                add(Calendar.DAY_OF_MONTH, i)
            }
            val isToday = DateUtils.isToday(current)
            val shiftA = if (compareProfiles != null) {
                ShiftConfig.getShiftForDate(current, compareProfiles.first)
            } else {
                ShiftConfig.getShiftForDate(current)
            }
            val shiftB = compareProfiles?.let {
                ShiftConfig.getShiftForDate(current, it.second)
            }
            val dateStr = DateUtils.formatShortDate(current)

            val epochDay = LocalDate.of(
                current.get(Calendar.YEAR),
                current.get(Calendar.MONTH) + 1,
                current.get(Calendar.DAY_OF_MONTH)
            ).toEpochDay()
            val dailyWeather = dailyForecasts[epochDay]

            views.setTextViewText(
                nameIds[i],
                if (isToday) "${dayNames[i]}·今" else dayNames[i]
            )
            views.setTextViewText(dateIds[i], dateStr)
            views.setTextViewText(
                weatherIds[i],
                dailyWeather?.widgetText() ?: context.getString(R.string.weather_unavailable_short)
            )
            views.setInt(nameIds[i], "setTextColor", if (isToday) highlightColor else defaultTextColor)
            views.setInt(dateIds[i], "setTextColor", if (isToday) highlightColor else defaultTextColor)
            views.setInt(weatherIds[i], "setTextColor", getWidgetDateRangeColor(context))

            val colorA = ShiftConfig.getShiftColor(shiftA)
            if (shiftB == null) {
                views.setViewVisibility(shiftBoxIds[i], View.VISIBLE)
                views.setViewVisibility(splitRowIds[i], View.GONE)
                views.setTextViewText(shiftIds[i], shiftA)
                views.setTextColorSafe(shiftIds[i], if (isToday) highlightColor else colorA)
                views.setInt(outlineIds[i], "setColorFilter", colorA)
            } else {
                val colorB = ShiftConfig.getShiftColor(shiftB)
                views.setViewVisibility(shiftBoxIds[i], View.GONE)
                views.setViewVisibility(splitRowIds[i], View.VISIBLE)
                views.setTextViewText(
                    shiftAIds[i],
                    context.getString(R.string.compare_shift_a, shiftA)
                )
                views.setTextViewText(
                    shiftBIds[i],
                    context.getString(R.string.compare_shift_b, shiftB)
                )
                views.setInt(shiftAIds[i], "setTextColor", if (isToday) highlightColor else colorA)
                views.setInt(shiftBIds[i], "setTextColor", if (isToday) highlightColor else colorB)
                views.setInt(outlineAIds[i], "setColorFilter", colorA)
                views.setInt(outlineBIds[i], "setColorFilter", colorB)
            }
        }

        // 日期范围标题
        val start = Calendar.getInstance().apply { timeInMillis = firstDay.timeInMillis }
        val end = Calendar.getInstance().apply {
            timeInMillis = firstDay.timeInMillis
            add(Calendar.DAY_OF_MONTH, 6)
        }
        views.setTextViewText(R.id.widgetDateRange, DateUtils.formatWeekRange(start, end))
        views.setInt(R.id.widgetDateRange, "setTextColor", getWidgetDateRangeColor(context))

        views.setTextViewText(R.id.widgetTitle, context.getString(R.string.widget_title_with_city, city.name))
        views.setInt(R.id.widgetTitle, "setTextColor", defaultTextColor)

        // 点击标题打开应用
        val intent = Intent(context, MainActivity::class.java)
        val pi = PendingIntent.getActivity(context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        views.setOnClickPendingIntent(R.id.widgetTitle, pi)

        return views
    }

    /**
     * 构建1x4精简小组件的 RemoteViews（始终只显示当前方案）
     */
    fun createShift1x4WidgetViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_shift_1x4)
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val firstDay = DateUtils.getFirstDayOfWeek(today)

        val nameIds = intArrayOf(
            R.id.day1Name, R.id.day2Name, R.id.day3Name, R.id.day4Name,
            R.id.day5Name, R.id.day6Name, R.id.day7Name
        )
        val dateIds = intArrayOf(
            R.id.day1Date, R.id.day2Date, R.id.day3Date, R.id.day4Date,
            R.id.day5Date, R.id.day6Date, R.id.day7Date
        )
        val shiftIds = intArrayOf(
            R.id.day1Shift, R.id.day2Shift, R.id.day3Shift, R.id.day4Shift,
            R.id.day5Shift, R.id.day6Shift, R.id.day7Shift
        )
        val defaultTextColor = getWidgetTextColor(context)
        val highlightColor = ContextCompat.getColor(context, R.color.highlight_today)

        for (i in 0..6) {
            val current = Calendar.getInstance().apply {
                timeInMillis = firstDay.timeInMillis
                add(Calendar.DAY_OF_MONTH, i)
            }
            val shift = ShiftConfig.getShiftForDate(current)
            val dateStr = DateUtils.formatShortDate(current)
            val shiftColor = ShiftConfig.getShiftColor(shift)
            val isToday = DateUtils.isToday(current)

            views.setTextViewText(nameIds[i], dayNames[i])
            views.setTextViewText(dateIds[i], dateStr)
            views.setTextViewText(shiftIds[i], shift)
            views.setInt(nameIds[i], "setTextColor", defaultTextColor)
            views.setInt(dateIds[i], "setTextColor", defaultTextColor)
            views.setInt(shiftIds[i], "setTextColor", if (isToday) highlightColor else shiftColor)

            if (isToday) {
                views.setInt(nameIds[i], "setTextColor", highlightColor)
                views.setInt(dateIds[i], "setTextColor", highlightColor)
            }
        }

        val city = WeatherCities.findById(SettingsManager.getWeatherCityId(context))
        val weather = WeatherRepository.getCached(context, city)
        views.setTextViewText(R.id.widgetWeatherIcon, weather?.icon ?: context.getString(R.string.weather_default_icon))
        views.setTextViewText(
            R.id.widgetWeatherText,
            weather?.let { "${it.cityName}\n${it.temperature}° ${it.description}" }
                ?: "${city.name}\n${context.getString(R.string.weather_unavailable)}"
        )
        views.setInt(R.id.widgetWeatherText, "setTextColor", defaultTextColor)

        // 为每个格子和天气区域添加点击事件
        val intent = Intent(context, MainActivity::class.java)
        val pi = PendingIntent.getActivity(context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val clickIds = arrayOf(R.id.weatherArea, R.id.day1, R.id.day2, R.id.day3, R.id.day4, R.id.day5, R.id.day6, R.id.day7)
        clickIds.forEach { views.setOnClickPendingIntent(it, pi) }

        return views
    }

    private fun RemoteViews.setTextColorSafe(viewId: Int, color: Int) {
        setInt(viewId, "setTextColor", color)
    }

    /**
     * 直接更新所有已添加的两种小组件（无需发送广播）
     */
    fun updateAllWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        // 标准小组件
        val component1 = android.content.ComponentName(context, ShiftWidget::class.java)
        val ids1 = manager.getAppWidgetIds(component1)
        ids1.forEach { id ->
            manager.updateAppWidget(id, createShiftWidgetViews(context))
        }
        // 1x4小组件
        val component2 = android.content.ComponentName(context, ShiftWidget1x4::class.java)
        val ids2 = manager.getAppWidgetIds(component2)
        ids2.forEach { id ->
            manager.updateAppWidget(id, createShift1x4WidgetViews(context))
        }
    }
}
