package com.dandatools.ui.framework

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import io.github.rosemoe.sora.widget.style.SelectionHandleStyle
import io.github.rosemoe.sora.widget.style.builtin.HandleStyleSideDrop

class EditorHandles(context: Context) : HandleStyleSideDrop(context) {
    private val size = 30f * context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        setScale(1.3f)
    }

    override fun draw(canvas: Canvas, handleType: Int, x: Float, y: Float, rowHeight: Int, color: Int, descriptor: SelectionHandleStyle.HandleDescriptor) {
        if (handleType != SelectionHandleStyle.HANDLE_TYPE_LEFT && handleType != SelectionHandleStyle.HANDLE_TYPE_RIGHT) {
            super.draw(canvas, handleType, x, y, rowHeight, color, descriptor)
            return
        }
        val left = handleType == SelectionHandleStyle.HANDLE_TYPE_LEFT
        val radius = size / 2f
        val center = if (left) x - radius else x + radius
        paint.color = color
        canvas.drawCircle(center, y + radius, radius, paint)
        canvas.drawRect(if (left) center else x, y, if (left) x else center, y + radius, paint)
        descriptor.set(center - radius, y, center + radius, y + size, if (left) SelectionHandleStyle.ALIGN_LEFT else SelectionHandleStyle.ALIGN_RIGHT)
    }
}
