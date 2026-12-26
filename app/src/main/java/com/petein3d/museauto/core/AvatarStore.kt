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
 * Loads a user-selected custom avatar (used for Meta Muse if set) or generates crisp
 * color-coded 512x512 emblems for Meta Muse, Antigravity, Claude, and Gemini Live.
 */
object AvatarStore {
    private const val AVATAR_FILE_NAME = "muse_avatar.jpg"
    private const val TARGET_SIZE = 512

    fun avatarFile(context: Context): File = File(context.filesDir, AVATAR_FILE_NAME)

    fun hasCustomAvatar(context: Context): Boolean = avatarFile(context).exists()

    fun loadAvatarBitmap(context: Context, agent: AiAgent = AiAgent.MUSE): Bitmap {
        if (agent == AiAgent.MUSE) {
            val file = avatarFile(context)
            if (file.exists()) {
                val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                if (decoded != null) return decoded
            }
        }
        return generateAgentBitmap(agent)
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
        MuseState.setStatus("Reset to default emblem")
    }

    fun generateAgentBitmap(agent: AiAgent): Bitmap {
        val bmp = Bitmap.createBitmap(TARGET_SIZE, TARGET_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val (bgStart, bgEnd, primaryHex, accentHex) = when (agent) {
            AiAgent.MUSE -> Quad("#0B1020", "#1B2A52", "#5B8CFF", "#38E8C6")
            AiAgent.ANTIGRAVITY -> Quad("#091622", "#14304B", "#38E8C6", "#5B8CFF")
            AiAgent.CLAUDE -> Quad("#22140D", "#4A2717", "#F08C55", "#FFD29D")
            AiAgent.GEMINI -> Quad("#10102A", "#2A1F5A", "#8B7CFF", "#4ADEDE")
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, TARGET_SIZE.toFloat(), TARGET_SIZE.toFloat(),
                Color.parseColor(bgStart),
                Color.parseColor(bgEnd),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, TARGET_SIZE.toFloat(), TARGET_SIZE.toFloat(), bgPaint)

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            color = Color.parseColor(accentHex)
            alpha = 155
        }
        canvas.drawCircle(256f, 256f, 168f, haloPaint)

        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 34f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.parseColor(primaryHex)
        }

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor(accentHex)
        }

        when (agent) {
            AiAgent.MUSE -> {
                val path = Path().apply {
                    moveTo(156f, 336f)
                    lineTo(156f, 198f)
                    lineTo(256f, 282f)
                    lineTo(356f, 198f)
                    lineTo(356f, 336f)
                }
                canvas.drawPath(path, glyphPaint)
                canvas.drawCircle(256f, 152f, 20f, dotPaint)
            }
            AiAgent.ANTIGRAVITY -> {
                val path = Path().apply {
                    moveTo(160f, 338f)
                    lineTo(256f, 152f)
                    lineTo(352f, 338f)
                    moveTo(194f, 284f)
                    lineTo(318f, 284f)
                }
                canvas.drawPath(path, glyphPaint)
                canvas.drawCircle(256f, 118f, 16f, dotPaint)
            }
            AiAgent.CLAUDE -> {
                // Warm starburst
                val rayPaint = Paint(glyphPaint).apply { strokeWidth = 24f }
                val cx = 256f
                val cy = 256f
                val r = 104f
                val d = 74f
                canvas.drawLine(cx, cy - r, cx, cy + r, rayPaint)
                canvas.drawLine(cx - r, cy, cx + r, cy, rayPaint)
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, rayPaint)
                canvas.drawLine(cx - d, cy + d, cx + d, cy - d, rayPaint)
                canvas.drawCircle(cx, cy, 24f, dotPaint)
            }
            AiAgent.GEMINI -> {
                val diamond = Path().apply {
                    moveTo(256f, 138f)
                    quadTo(266f, 246f, 374f, 256f)
                    quadTo(266f, 266f, 256f, 374f)
                    quadTo(246f, 266f, 138f, 256f)
                    quadTo(246f, 246f, 256f, 138f)
                    close()
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.parseColor(primaryHex)
                }
                canvas.drawPath(diamond, fillPaint)
                canvas.drawCircle(256f, 256f, 22f, dotPaint)
            }
        }

        return bmp
    }

    private data class Quad(val a: String, val b: String, val c: String, val d: String)
}
