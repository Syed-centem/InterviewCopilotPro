package com.interviewcopilot.core.common

import android.graphics.Bitmap
import com.interviewcopilot.core.model.FillerWordStat
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

object FillerWordAnalyzer {

    private val trackedPatterns: List<Pair<String, Regex>> = listOf(
        "um" to Regex("\\bum+\\b", RegexOption.IGNORE_CASE),
        "uh" to Regex("\\buh+\\b", RegexOption.IGNORE_CASE),
        "like" to Regex("\\blike\\b", RegexOption.IGNORE_CASE),
        "you know" to Regex("\\byou know\\b", RegexOption.IGNORE_CASE),
        "basically" to Regex("\\bbasically\\b", RegexOption.IGNORE_CASE),
        "actually" to Regex("\\bactually\\b", RegexOption.IGNORE_CASE),
        "so yeah" to Regex("\\bso yeah\\b", RegexOption.IGNORE_CASE),
        "sort of" to Regex("\\bsort of\\b", RegexOption.IGNORE_CASE),
        "kind of" to Regex("\\bkind of\\b", RegexOption.IGNORE_CASE)
    )

    fun analyze(candidateTexts: List<String>): List<FillerWordStat> {
        if (candidateTexts.isEmpty()) return emptyList()
        val combined = candidateTexts.joinToString(" ")
        return trackedPatterns.mapNotNull { (label, regex) ->
            val count = regex.findAll(combined).count()
            if (count > 0) FillerWordStat(word = label, count = count) else null
        }.sortedByDescending { it.count }
    }
}

@Singleton
class BitmapCompressor @Inject constructor() {

    fun downscaleForVision(source: Bitmap, maxEdgePx: Int = 1280, quality: Int = 82): Bitmap {
        val width = source.width
        val height = source.height
        val longest = max(width, height)
        val scaled = if (longest > maxEdgePx && longest > 0) {
            val ratio = maxEdgePx.toFloat() / longest.toFloat()
            val targetW = max(1, (width * ratio).roundToInt())
            val targetH = max(1, (height * ratio).roundToInt())
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source
        }

        // Round-trip through JPEG to bound payload size while returning a clean ARGB bitmap for Gemini SDK
        val stream = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        if (scaled !== source) {
            scaled.recycle()
        }
        val bytes = stream.toByteArray()
        return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: source
    }
}
