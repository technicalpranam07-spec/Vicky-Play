package com.vickyplay.app.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import com.vickyplay.app.R

class AspectFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    var aspectRatio: Float = 16f / 9f
        set(value) {
            field = if (value > 0f) value else 16f / 9f
            requestLayout()
        }

    init {
        val array = context.obtainStyledAttributes(attrs, R.styleable.AspectFrameLayout)
        aspectRatio = array.getFloat(R.styleable.AspectFrameLayout_aspectRatio, aspectRatio)
        array.recycle()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        if (width <= 0) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val height = (width / aspectRatio).toInt()
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
        )
    }
}
