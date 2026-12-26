package com.example.myappdemo

/**
 * 日历格子数据类
 * @param year 年份
 * @param month 月份，0-based (0=1月)
 * @param day 日，1-based
 * @param shift 班次（白、夜、休）
 * @param isCurrentMonth 是否属于当前显示月份
 * @param compareShiftA 对比模式：左侧 A 方案的班次（未开启时为 null）
 * @param compareShiftB 对比模式：右侧 B 方案的班次（未开启时为 null）
 */
data class CalendarDay(
    val year: Int,
    val month: Int,   // 0-based
    val day: Int,
    val shift: String,
    val isCurrentMonth: Boolean,
    val compareShiftA: String? = null,
    val compareShiftB: String? = null
)
