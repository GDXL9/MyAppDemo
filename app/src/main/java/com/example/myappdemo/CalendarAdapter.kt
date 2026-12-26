package com.example.myappdemo

import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.example.myappdemo.databinding.ItemCalendarDayBinding

/**
 * 日历适配器。
 *
 * 普通模式：整格使用该班次在全局颜色表里的颜色；
 * 对比模式：左半分色 = A 方案班次颜色，右半分色 = B 方案班次颜色，同一行在左右半区分别显示班次。
 */
class CalendarAdapter(
    private val context: android.content.Context,
    private val daysList: List<CalendarDay>,
    private val todayCheck: (CalendarDay) -> Boolean,
    private val onItemClick: (year: Int, month: Int, day: Int) -> Unit
) : BaseAdapter() {

    private val density = context.resources.displayMetrics.density
    private val cornerRadius = 12f * density
    private val todayBorderWidth = 2.5f * density
    private val highlightColor = ContextCompat.getColor(context, R.color.highlight_today)
    private val padH = (8f * density).toInt()
    private val padV = (8f * density).toInt()
    private val dayPillPadH = (5f * density).toInt()
    private val dayPillCornerRadius = 8f * density

    override fun getCount() = daysList.size
    override fun getItem(position: Int) = daysList[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val binding = if (convertView == null) {
            val itemBinding = ItemCalendarDayBinding.inflate(LayoutInflater.from(context), parent, false)
            itemBinding.root.tag = itemBinding
            itemBinding
        } else {
            convertView.tag as ItemCalendarDayBinding
        }

        val item = daysList[position]
        val isToday = todayCheck(item)
        val border = if (isToday) highlightColor else null
        val compareA = item.compareShiftA
        val compareB = item.compareShiftB
        val isCompare = compareA != null && compareB != null

        binding.dayText.text = item.day.toString()

        val alpha = if (item.isCurrentMonth) 1f else 0.45f
        binding.dayText.alpha = alpha
        binding.shiftText.alpha = alpha
        binding.shiftTextB.alpha = alpha

        if (isCompare) {
            val colorA = ShiftConfig.getShiftColor(compareA!!)
            val colorB = ShiftConfig.getShiftColor(compareB!!)
            binding.root.background = ShiftCellDrawable(
                colorA, colorB, border, cornerRadius, todayBorderWidth
            )
            // 日期数字位于 A/B 两块底色交界处，单一字色在强烈反差底色上必然有一侧看不清。
            // 用交界处的混合色做圆角底片，再按该底片选高对比字色，保证 A/B 任意配色都可读。
            val blended = ColorUtils.blendARGB(colorA, colorB, 0.5f)
            binding.dayText.setTextColor(ShiftPalette.contrastTextColor(blended))
            binding.dayText.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dayPillCornerRadius
                setColor(blended)
            }
            binding.dayText.setPadding(dayPillPadH, 0, dayPillPadH, 0)
            binding.shiftText.setTextColor(ShiftPalette.contrastTextColor(colorA))
            binding.shiftTextB.setTextColor(ShiftPalette.contrastTextColor(colorB))
            binding.shiftText.text = context.getString(R.string.compare_shift_a, compareA)
            binding.shiftTextB.text = context.getString(R.string.compare_shift_b, compareB)
            binding.shiftTextB.visibility = View.VISIBLE
            // 横向不加内边距，让两个等宽文字区的中心与左右两个半色块的中心对齐
            binding.root.setPadding(0, padV / 2, 0, padV / 2)
            binding.shiftText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            binding.shiftTextB.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            val rowParams = binding.shiftRow.layoutParams as LinearLayout.LayoutParams
            rowParams.topMargin = (1f * density).toInt()
            binding.shiftRow.layoutParams = rowParams
        } else {
            val color = ShiftConfig.getShiftColor(item.shift)
            binding.root.background = ShiftCellDrawable(
                color, null, border, cornerRadius, todayBorderWidth
            )
            val textColor = ShiftPalette.contrastTextColor(color)
            binding.dayText.background = null
            binding.dayText.setPadding(0, 0, 0, 0)
            binding.dayText.setTextColor(textColor)
            binding.shiftText.setTextColor(textColor)
            binding.shiftText.text = item.shift
            binding.shiftTextB.visibility = View.GONE
            binding.root.setPadding(padH, padV, padH, padV)
            binding.shiftText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val rowParams = binding.shiftRow.layoutParams as LinearLayout.LayoutParams
            rowParams.topMargin = (4f * density).toInt()
            binding.shiftRow.layoutParams = rowParams
        }

        binding.root.setOnClickListener {
            onItemClick(item.year, item.month, item.day)
        }

        return binding.root
    }
}
