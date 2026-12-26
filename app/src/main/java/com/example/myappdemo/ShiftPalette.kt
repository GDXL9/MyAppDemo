package com.example.myappdemo

import java.util.Locale

/**
 * 与 Android 无关的班次配色工具，方便单元测试。
 */
object ShiftPalette {

    const val SHIFT_DAY = "白"
    const val SHIFT_NIGHT = "夜"
    const val SHIFT_REST = "休"

    val BASE_SHIFT_NAMES: List<String> = listOf(SHIFT_DAY, SHIFT_NIGHT, SHIFT_REST)

    /** 默认三个班次之外，新班次自动从这里挑一个还没用过的颜色 */
    val PRESET_COLORS: List<Int> = listOf(
        0xFF64B5F6.toInt(), 0xFFB0BEC5.toInt(), 0xFF81C784.toInt(),
        0xFFFFB74D.toInt(), 0xFFBA68C8.toInt(), 0xFFF06292.toInt(),
        0xFF4DB6AC.toInt(), 0xFFE57373.toInt(), 0xFFFFD54F.toInt(),
        0xFF9575CD.toInt(), 0xFF4FC3F7.toInt(), 0xFFAED581.toInt(),
        0xFFA1887F.toInt(), 0xFF90A4AE.toInt(), 0xFF7986CB.toInt(),
        0xFFFF8A65.toInt(), 0xFFDCE775.toInt(), 0xFFBCAAA4.toInt()
    )

    /**
     * 解析用户输入的 #RRGGBB（也接受不带 # 的写法），返回不透明 ARGB；格式不对返回 null。
     */
    fun parseHexColor(input: String): Int? {
        var value = input.trim()
        if (value.startsWith("#")) value = value.substring(1)
        if (value.length != 6 || !value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return null
        }
        return (0xFF000000L or value.toLong(16)).toInt()
    }

    /** 转成 #RRGGBB，用于输入框回显（忽略透明度） */
    fun toHexColor(color: Int): String {
        return String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)
    }

    /** WCAG 相对亮度（0..1） */
    fun relativeLuminance(color: Int): Double {
        fun linear(channel: Int): Double {
            val c = channel / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        val r = linear((color shr 16) and 0xFF)
        val g = linear((color shr 8) and 0xFF)
        val b = linear(color and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** 在黑色和白色之间选与该背景对比度更高的文字颜色 */
    fun contrastTextColor(color: Int): Int {
        val luminance = relativeLuminance(color)
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val blackContrast = (luminance + 0.05) / 0.05
        val whiteContrast = 1.05 / (luminance + 0.05)
        return if (blackContrast >= whiteContrast) black else white
    }

    /** 从预设色板中选第一个没被使用的颜色；色板用尽时退回第一个预设色 */
    fun nextUnusedColor(usedColors: Collection<Int>): Int {
        return PRESET_COLORS.firstOrNull { it !in usedColors } ?: PRESET_COLORS.first()
    }
}
