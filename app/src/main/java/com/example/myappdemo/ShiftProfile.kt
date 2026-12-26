package com.example.myappdemo

import java.time.LocalDate
import java.util.Calendar

/**
 * 一套排班方案：名称、班次周期和基准日期。
 * baseMonth 沿用 Calendar 的 0-based（0 = 1 月）。
 */
data class ShiftProfile(
    val id: String,
    val name: String,
    val cycle: List<String>,
    val baseYear: Int,
    val baseMonth: Int,
    val baseDay: Int
) {
    fun baseCalendar(): Calendar = Calendar.getInstance().apply {
        set(baseYear, baseMonth, baseDay, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }

    fun baseLocalDate(): LocalDate = LocalDate.of(baseYear, baseMonth + 1, baseDay)
}

/**
 * 方案对比的持久化/生效状态。aId、bId 在只有一份方案时可能为 null。
 */
data class CompareState(
    val enabled: Boolean,
    val aId: String?,
    val bId: String?
)
