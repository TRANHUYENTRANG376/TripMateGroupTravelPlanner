package vn.udn.ute.tripmate.utils

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button

object AppTheme {

    fun setupButton(button: Button) {
        val background = GradientDrawable().apply {
            setColor(AppColors.Primary)
            cornerRadius = AppDimens.CORNER_RADIUS.toFloat()
        }

        button.background = background
        button.setTextColor(AppColors.White)
        button.textSize = 16f
        button.typeface = Typeface.DEFAULT_BOLD
        button.gravity = Gravity.CENTER
        button.backgroundTintList = ColorStateList.valueOf(AppColors.Primary)
    }
}
