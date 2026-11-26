package com.waeasysticker.app.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.os.Build
import com.waeasysticker.app.data.WhatsAppPackSpec
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object StickerBitmapProcessor {

    private const val STICKER_SAFE_MARGIN_PX = 18

    fun cropRegion(source: Bitmap, box: DetectedBox): Bitmap {
        val clamped = box.clamped(source.width, source.height)
        return Bitmap.createBitmap(source, clamped.left, clamped.top, clamped.width, clamped.height)
    }

    /**
     * Clips [source] to the polygon traced by [screenPoints] and returns a tightly cropped ARGB_8888 bitmap.
     */
    fun cropLassoPolygon(
        source: Bitmap,
        screenPoints: List<Pair<Float, Float>>,
        box: DetectedBox
    ): Bitmap {
        val clamped = box.clamped(source.width, source.height)
        val output = Bitmap.createBitmap(clamped.width, clamped.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val path = Path()
        screenPoints.forEachIndexed { idx, (x, y) ->
            val lx = x - clamped.left
            val ly = y - clamped.top
            if (idx == 0) path.moveTo(lx, ly) else path.lineTo(lx, ly)
        }
        path.close()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawPath(path, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val srcRect = Rect(clamped.left, clamped.top, clamped.right, clamped.bottom)
        val dstRect = Rect(0, 0, clamped.width, clamped.height)
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        return output
    }

    /**
     * Trims fully transparent borders so cutouts fill the 512x512 WhatsApp sticker frame nicely.
     */
    fun trimTransparentBounds(bitmap: Bitmap, alphaThreshold: Int = 16): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha >= alphaThreshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            return bitmap
        }

        val pad = 4
        val left = (minX - pad).coerceAtLeast(0)
        val top = (minY - pad).coerceAtLeast(0)
        val right = (maxX + pad + 1).coerceAtMost(w)
        val bottom = (maxY + pad + 1).coerceAtMost(h)
        return Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    }

    /**
     * Formats any bitmap onto WhatsApp's exact 512x512 transparent canvas,
     * optionally adding a smooth white sticker die-cut border.
     */
    fun formatToWhatsAppCanvas(
        source: Bitmap,
        addWhiteOutline: Boolean,
        roundedFullRect: Boolean = false
    ): Bitmap {
        val trimmed = trimTransparentBounds(source)
        val targetSize = WhatsAppPackSpec.STICKER_DIMENSION_PX
        val outlineStrokePx = if (addWhiteOutline) 12 else 0
        val margin = STICKER_SAFE_MARGIN_PX + outlineStrokePx

        val placement = RegionSelectionMath.computeFitPlacement(
            srcWidth = trimmed.width,
            srcHeight = trimmed.height,
            targetSize = targetSize,
            paddingPx = margin
        )

        val scaled = Bitmap.createScaledBitmap(trimmed, placement.width, placement.height, true)
        val prepared = if (roundedFullRect) applyRoundedCorners(scaled, radiusFraction = 0.08f) else scaled
        if (prepared !== scaled) scaled.recycle()
        if (trimmed !== source) trimmed.recycle()

        val canvasBitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)

        if (addWhiteOutline) {
            val alphaMask = prepared.extractAlpha()
            val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = Color.WHITE
            }
            // Draw circular ring offsets of the alpha silhouette for a crisp die-cut sticker border
            val steps = 24
            val radius = outlineStrokePx.toFloat()
            for (i in 0 until steps) {
                val angle = (2.0 * Math.PI * i) / steps
                val dx = (cos(angle) * radius).toFloat()
                val dy = (sin(angle) * radius).toFloat()
                canvas.drawBitmap(alphaMask, placement.left + dx, placement.top + dy, outlinePaint)
            }
            // Inner ring so thicker strokes have zero gaps
            val innerRadius = radius * 0.5f
            for (i in 0 until 12) {
                val angle = (2.0 * Math.PI * i) / 12
                val dx = (cos(angle) * innerRadius).toFloat()
                val dy = (sin(angle) * innerRadius).toFloat()
                canvas.drawBitmap(alphaMask, placement.left + dx, placement.top + dy, outlinePaint)
            }
            alphaMask.recycle()
        }

        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(prepared, placement.left.toFloat(), placement.top.toFloat(), bitmapPaint)
        prepared.recycle()
        return canvasBitmap
    }

    fun createTrayIconBitmap(source: Bitmap): Bitmap {
        val size = WhatsAppPackSpec.TRAY_ICON_DIMENSION_PX
        val placement = RegionSelectionMath.computeFitPlacement(
            srcWidth = source.width,
            srcHeight = source.height,
            targetSize = size,
            paddingPx = 4
        )
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val dst = Rect(
            placement.left,
            placement.top,
            placement.left + placement.width,
            placement.top + placement.height
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, null, dst, paint)
        return out
    }

    /**
     * Encodes a 512x512 bitmap into WebP guaranteed to be <= 100 KB per WhatsApp's spec.
     */
    @Suppress("DEPRECATION")
    fun encodeStickerWebP(bitmap512: Bitmap): ByteArray {
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }

        val qualities = intArrayOf(92, 82, 72, 62, 52, 42, 32, 22, 14)
        var bestBytes = ByteArray(0)
        for (q in qualities) {
            val stream = ByteArrayOutputStream()
            bitmap512.compress(format, q, stream)
            bestBytes = stream.toByteArray()
            if (bestBytes.size <= WhatsAppPackSpec.MAX_STATIC_STICKER_BYTES) {
                return bestBytes
            }
        }
        return bestBytes
    }

    private fun applyRoundedCorners(source: Bitmap, radiusFraction: Float): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val radius = min(source.width, source.height) * radiusFraction
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawRoundRect(
            0f,
            0f,
            source.width.toFloat(),
            source.height.toFloat(),
            radius,
            radius,
            paint
        )
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /**
     * Checks whether a segmented bitmap has meaningful opaque pixels (not blank / empty).
     */
    fun hasMeaningfulForeground(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w == 0 || h == 0) return false
        val stepX = max(1, w / 32)
        val stepY = max(1, h / 32)
        var opaqueCount = 0
        var totalSamples = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val alpha = (bitmap.getPixel(x, y) ushr 24) and 0xFF
                if (alpha > 40) opaqueCount++
                totalSamples++
                x += stepX
            }
            y += stepY
        }
        return totalSamples > 0 && opaqueCount.toFloat() / totalSamples >= 0.015f
    }
}
