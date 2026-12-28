package com.retrogames.ps1.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.LruCache
import android.util.TypedValue

object UiTheme {

    val BG_CHARCOAL = Color.parseColor("#0E0F14")
    val BG_SURFACE = Color.parseColor("#171923")
    val BG_SURFACE_FOCUSED = Color.parseColor("#212536")
    val ACCENT_PURPLE = Color.parseColor("#7C6CF6")
    val ACCENT_BLUE = Color.parseColor("#4F8EF7")
    val BORDER_SUBTLE = Color.parseColor("#2A2F42")
    val TEXT_PRIMARY = Color.parseColor("#F1F3F9")
    val TEXT_SECONDARY = Color.parseColor("#9BA3BA")
    val TEXT_MUTED = Color.parseColor("#6D758F")

    // Tiny thumbnail cache (~200KB-600KB max) safe for 1GB RAM TV boxes
    private val thumbCache = object : LruCache<String, Bitmap>(20) {}

    fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    fun cardBackground(context: Context, focused: Boolean, radiusDp: Int = 8): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            if (focused) {
                setColor(BG_SURFACE_FOCUSED)
                setStroke(dp(context, 2), ACCENT_PURPLE)
            } else {
                setColor(BG_SURFACE)
                setStroke(dp(context, 1), BORDER_SUBTLE)
            }
        }
    }

    fun buttonBackground(context: Context, focused: Boolean, primary: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 6).toFloat()
            when {
                focused && primary -> {
                    setColor(ACCENT_PURPLE)
                    setStroke(dp(context, 2), Color.parseColor("#C2B8FF"))
                }
                focused -> {
                    setColor(BG_SURFACE_FOCUSED)
                    setStroke(dp(context, 2), ACCENT_BLUE)
                }
                primary -> {
                    setColor(ACCENT_BLUE)
                    setStroke(dp(context, 1), Color.parseColor("#6EA4FA"))
                }
                else -> {
                    setColor(BG_SURFACE)
                    setStroke(dp(context, 1), BORDER_SUBTLE)
                }
            }
        }
    }

    fun decodeThumbnail(context: Context, uriStr: String, targetSize: Int = 200): Bitmap? {
        thumbCache.get(uriStr)?.let { return it }
        return try {
            val uri = Uri.parse(uriStr)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (bounds.outWidth / sample > targetSize * 2 || bounds.outHeight / sample > targetSize * 2) {
                sample *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            if (bmp != null) thumbCache.put(uriStr, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    fun clearThumbCache() {
        thumbCache.evictAll()
    }
}
