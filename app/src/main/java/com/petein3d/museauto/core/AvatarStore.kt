package com.petein3d.museauto.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Loads a user-selected custom Muse avatar (512x512 JPEG stored privately) or renders
 * a crisp procedural Muse Auto emblem bitmap for Android Auto Now Playing artwork.
 */
object AvatarStore {
    private const val AVATAR_FILE_NAME = "muse_avatar.jpg"
    private const val TARGET_SIZE = 512

    fun avatarFile(context: Context): File = File(context.filesDir, AVATAR_FILE_NAME)

    fun hasCustomAvatar(context: Context): Boolean = avatarFile(context).exists()

    fun loadAvatarBitmap(context: Context): Bitmap {
        val file = avatarFile(context)
        if (file.exists()) {
            val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            if (decoded != null) return decoded
        }
        return generateDefaultBitmap()
    }

    fun saveCustomAvatar(context: Context, sourceUri: Uri): Boolean {
        return runCatching {
            val raw = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input)
            } ?: return false

            val squareSize = min(raw.width, raw.height)
            val x = (raw.width - squareSize) / 2
            val y = (raw.height - squareSize) / 2
            val cropped = Bitmap.createBitmap(raw, x, y, squareSize, squareSize)
            val scaled = Bitmap.createScaledBitmap(cropped, TARGET_SIZE, TARGET_SIZE, true)

            FileOutputStream(avatarFile(context)).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            if (cropped !== raw) cropped.recycle()
            if (scaled !== cropped) scaled.recycle()
            raw.recycle()
            MuseState.setStatus("Custom Muse avatar saved")
            true
        }.getOrElse { err ->
            MuseState.log("Avatar import failed: ${err.message}")
            false
        }
    }

    fun clearCustomAvatar(context: Context) {
        val file = avatarFile(context)
        if (file.exists()) file.delete()
        MuseState.setStatus("Reset to default Muse Auto emblem")
    }

    fun generateDefaultBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(TARGET_SIZE, TARGET_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, TARGET_SIZE.toFloat(), TARGET_SIZE.toFloat(),
                Color.parseColor("#0B1020"),
                Color.parseColor("#1B2A52"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, TARGET_SIZE.toFloat(), TARGET_SIZE.toFloat(), bgPaint)

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            color = Color.parseColor("#38E8C6")
            alpha = 150
        }
        canvas.drawCircle(256f, 256f, 162f, haloPaint)

        val mPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 34f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.parseColor("#5B8CFF")
        }
        val path = Path().apply {
            moveTo(156f, 336f)
            lineTo(156f, 198f)
            lineTo(256f, 282f)
            lineTo(356f, 198f)
            lineTo(356f, 336f)
        }
        canvas.drawPath(path, mPaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#38E8C6")
        }
        canvas.drawCircle(256f, 152f, 20f, dotPaint)

        return bmp
    }
}
