package com.example.myappdemo

import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.Bundle
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.ViewModelProvider
import com.example.myappdemo.databinding.ActivityMainBinding
import com.google.android.material.chip.Chip
import java.util.Calendar
import kotlin.math.abs

/**
 * 主活动。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: CalendarViewModel
    private lateinit var adapter: CalendarAdapter

    private val swipeThresholdPx: Float by lazy {
        64f * resources.displayMetrics.density
    }

    private var calendarSwipeTracking = false
    private val calendarSwipeDetector: GestureDetector by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (abs(dx) >= swipeThresholdPx && abs(dx) > abs(dy) * 1.2f) {
                    // 往左滑看下个月，往右滑看上个月
                    changeMonth(if (dx < 0) 1 else -1)
                    return true
                }
                return false
            }
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        viewModel = ViewModelProvider(this).get(CalendarViewModel::class.java)

        // 初始化 ShiftConfig（从 SharedPreferences 读取）
        ShiftConfig.init(this)

        refreshCalendar()
        rebuildProfileChips()
        refreshLegend()

        // 更新小组件
        WidgetViewsFactory.updateAllWidgets(this)
        WidgetUpdateReceiver.setDailyUpdate(this)

        binding.prevMonthButton.setOnClickListener { changeMonth(-1) }
        binding.nextMonthButton.setOnClickListener { changeMonth(1) }
        binding.btnBackToCurrent.setOnClickListener { goToCurrentMonth() }
        binding.monthYearButton.setOnClickListener { showYearMonthPicker() }
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            binding.monthYearButton,
            12,
            20,
            1,
            TypedValue.COMPLEX_UNIT_SP
        )
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.btnRefreshWeather.setOnClickListener { refreshWeather(forceRefresh = true) }
        refreshWeather()
        WeatherUpdateJobService.ensurePeriodic(this)
    }

    /**
     * 日期格自身有 OnClickListener 时会成为触摸目标，挂在 GridView 上的 OnTouchListener
     * 收不到完整手势。因此在 Activity 分发前喂给手势检测器，只在 DOWN 落在日历区域时开始追踪。
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!::binding.isInitialized) return super.dispatchTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val rect = Rect()
                val insideCalendar = binding.calendarGrid.getGlobalVisibleRect(rect) &&
                    rect.contains(ev.rawX.toInt(), ev.rawY.toInt())
                calendarSwipeTracking = insideCalendar
                if (insideCalendar) calendarSwipeDetector.onTouchEvent(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                if (calendarSwipeTracking) calendarSwipeDetector.onTouchEvent(ev)
            }
            MotionEvent.ACTION_UP -> {
                if (calendarSwipeTracking) {
                    calendarSwipeTracking = false
                    if (calendarSwipeDetector.onTouchEvent(ev)) {
                        // 翻页已经发生：给原点击目标发 CANCEL，避免同时触发日期点击
                        val cancelEvent = MotionEvent.obtain(ev)
                        cancelEvent.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancelEvent)
                        cancelEvent.recycle()
                        return true
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (calendarSwipeTracking) {
                    calendarSwipeTracking = false
                    calendarSwipeDetector.onTouchEvent(ev)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        // 从设置界面返回后刷新日历、方案与图例
        ShiftConfig.init(this)
        refreshCalendar()
        rebuildProfileChips()
        refreshLegend()
        refreshWeather()
    }

    /** 主界面点击方案卡片即可切换当前方案并立即生效 */
    private fun switchProfile(profileId: String) {
        if (profileId == ShiftConfig.getActiveProfile().id) {
            rebuildProfileChips()
            return
        }
        if (!SettingsManager.setActiveProfile(this, profileId)) return
        ShiftConfig.init(this)
        WidgetViewsFactory.updateAllWidgets(this)
        refreshCalendar()
        rebuildProfileChips()
        refreshLegend()
    }

    private fun rebuildProfileChips() {
        val group = binding.mainProfileChipGroup
        group.removeAllViews()
        group.isSelectionRequired = true
        val activeId = ShiftConfig.getActiveProfile().id
        var checkedChipId = View.NO_ID
        for (profile in ShiftConfig.getProfiles()) {
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = profile.name
                isCheckable = true
                isChecked = false
                setEnsureMinTouchTargetSize(false)
                setOnClickListener { switchProfile(profile.id) }
            }
            if (profile.id == activeId) checkedChipId = chip.id
            group.addView(chip)
        }
        if (checkedChipId != View.NO_ID) {
            group.check(checkedChipId)
        }
    }

    /** 日历下方的颜色—班次图例；对比时列出两份方案用到的全部班次 */
    private fun refreshLegend() {
        val compare = ShiftConfig.getCompareProfiles()
        if (compare != null) {
            binding.tvCompareSummary.visibility = View.VISIBLE
            binding.tvCompareSummary.text = getString(
                R.string.compare_summary,
                compare.first.name,
                compare.second.name
            )
        } else {
            binding.tvCompareSummary.visibility = View.GONE
        }

        val names = LinkedHashSet<String>()
        if (compare != null) {
            names.addAll(compare.first.cycle)
            names.addAll(compare.second.cycle)
        } else {
            names.addAll(ShiftConfig.getActiveProfile().cycle)
        }

        val group = binding.legendChipGroup
        group.removeAllViews()
        for (name in names) {
            val color = ShiftConfig.getShiftColor(name)
            val chip = Chip(this).apply {
                text = name
                isCheckable = false
                isClickable = false
                isFocusable = false
                setEnsureMinTouchTargetSize(false)
                setTextColor(ShiftPalette.contrastTextColor(color))
                chipBackgroundColor = ColorStateList.valueOf(color)
                chipStrokeWidth = 0f
            }
            group.addView(chip)
        }
    }

    private fun refreshWeather(forceRefresh: Boolean = false) {
        val city = WeatherCities.findById(SettingsManager.getWeatherCityId(this))
        binding.weatherCity.text = city.name
        binding.weatherDetail.text = getString(R.string.weather_loading)
        binding.btnRefreshWeather.isEnabled = false
        WeatherRepository.load(this, forceRefresh) { weather ->
            binding.btnRefreshWeather.isEnabled = true
            if (weather == null) {
                binding.weatherIcon.text = getString(R.string.weather_default_icon)
                binding.weatherDetail.text = getString(R.string.weather_unavailable)
            } else {
                binding.weatherCity.text = weather.cityName
                binding.weatherIcon.text = weather.icon
                binding.weatherDetail.text = "${weather.temperature}°C · ${weather.description}"
                WidgetViewsFactory.updateAllWidgets(this)
            }
        }
    }

    private fun changeMonth(delta: Int) {
        var newMonth = viewModel.currentMonth + delta
        var newYear = viewModel.currentYear
        if (newMonth < 0) {
            newMonth = 11
            newYear--
        } else if (newMonth > 11) {
            newMonth = 0
            newYear++
        }
        viewModel.updateMonth(newYear, newMonth)
        refreshCalendar()
    }

    /** 回到今天所在的月份；当前方案、对比开关等状态保持不变 */
    private fun goToCurrentMonth() {
        val now = Calendar.getInstance()
        val year = now.get(Calendar.YEAR)
        val month = now.get(Calendar.MONTH)
        if (year == viewModel.currentYear && month == viewModel.currentMonth) return
        viewModel.updateMonth(year, month)
        refreshCalendar()
    }

    /** 已知班次给默认时间说明，其他自定义班次按班次名显示 */
    private fun shiftTimeDescription(shift: String): String = when (shift) {
        ShiftPalette.SHIFT_DAY -> getString(R.string.shift_day_time)
        ShiftPalette.SHIFT_NIGHT -> getString(R.string.shift_night_time)
        ShiftPalette.SHIFT_REST -> getString(R.string.shift_rest)
        else -> getString(R.string.shift_custom_time)
    }

    private fun showDayDetail(year: Int, month: Int, day: Int) {
        val dateCal = Calendar.getInstance().apply { set(year, month, day, 0, 0, 0) }
        val compare = ShiftConfig.getCompareProfiles()
        val toastText = if (compare == null) {
            val shift = ShiftConfig.getShiftForDate(dateCal)
            getString(
                R.string.shift_format,
                year,
                month + 1,
                day,
                shift,
                shiftTimeDescription(shift)
            )
        } else {
            val shiftA = ShiftConfig.getShiftForDate(dateCal, compare.first)
            val shiftB = ShiftConfig.getShiftForDate(dateCal, compare.second)
            buildString {
                append(getString(R.string.compare_toast_title, year, month + 1, day))
                append('\n')
                append(
                    getString(
                        R.string.compare_toast_line,
                        getString(R.string.compare_label_a),
                        compare.first.name,
                        shiftA,
                        shiftTimeDescription(shiftA)
                    )
                )
                append('\n')
                append(
                    getString(
                        R.string.compare_toast_line,
                        getString(R.string.compare_label_b),
                        compare.second.name,
                        shiftB,
                        shiftTimeDescription(shiftB)
                    )
                )
            }
        }
        Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
    }

    private fun refreshCalendar() {
        binding.monthYearButton.text = viewModel.getMonthTitle()

        val daysList = viewModel.generateCalendarDays()

        val today = Calendar.getInstance()
        val todayYear = today.get(Calendar.YEAR)
        val todayMonth = today.get(Calendar.MONTH)
        val todayDay = today.get(Calendar.DAY_OF_MONTH)
        val isAtCurrentMonth = viewModel.currentYear == todayYear && viewModel.currentMonth == todayMonth
        binding.btnBackToCurrent.isEnabled = !isAtCurrentMonth
        binding.btnBackToCurrent.alpha = if (isAtCurrentMonth) 0.45f else 1f

        adapter = CalendarAdapter(
            this,
            daysList,
            todayCheck = { item ->
                item.year == todayYear && item.month == todayMonth && item.day == todayDay
            }
        ) { year, month, day ->
            showDayDetail(year, month, day)
        }
        binding.calendarGrid.adapter = adapter
    }

    private fun showYearMonthPicker() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_year_month, null)
        val yearPicker = dialogView.findViewById<android.widget.NumberPicker>(R.id.yearPicker)
        val monthPicker = dialogView.findViewById<android.widget.NumberPicker>(R.id.monthPicker)

        val now = Calendar.getInstance()
        yearPicker.minValue = now.get(Calendar.YEAR) - 10
        yearPicker.maxValue = now.get(Calendar.YEAR) + 10
        yearPicker.value = viewModel.currentYear

        monthPicker.minValue = 1
        monthPicker.maxValue = 12
        monthPicker.value = viewModel.currentMonth + 1

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.year_month))
            .setView(dialogView)
            .setPositiveButton(getString(R.string.confirm)) { _, _ ->
                val year = yearPicker.value
                val month = monthPicker.value - 1
                if (year != viewModel.currentYear || month != viewModel.currentMonth) {
                    viewModel.updateMonth(year, month)
                    refreshCalendar()
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }
}
