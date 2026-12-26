package com.suci.vocab.domain.photoscan

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.suci.vocab.data.db.WordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object OfflineRedInkExtractor {
    suspend fun extractWords(
        bitmap: Bitmap,
        redInkOnly: Boolean,
        localDictionary: List<WordEntity>,
        wordbookNameMap: Map<Long, String> = emptyMap()
    ): List<ExtractedWordCandidate> = withContext(Dispatchers.Default) {
        val working = scaleDownIfNeeded(bitmap, maxSide = 1800)
        val visionText = recognizeLatinText(working)

        val w = working.width
        val h = working.height
        val pixels = IntArray(w * h)
        working.getPixels(pixels, 0, w, 0, 0, w, h)

        val seen = mutableSetOf<String>()
        val results = mutableListOf<ExtractedWordCandidate>()

        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                for (element in line.elements) {
                    val cleaned = PhotoScanParser.cleanToken(element.text)
                    if (!PhotoScanParser.isCandidateEnglishWord(cleaned)) continue

                    val box = element.boundingBox ?: continue
                    val category = if (redInkOnly) {
                        classifyRedInkAroundBox(pixels, w, h, box) ?: continue
                    } else {
                        ScanSourceCategory.OTHER
                    }

                    val key = cleaned.lowercase()
                    if (!seen.add(key)) continue

                    results.add(
                        ExtractedWordCandidate(
                            word = cleaned,
                            sourceCategory = category,
                            sourceTag = if (category == ScanSourceCategory.OTHER) "离线 OCR" else category.label,
                            selected = true
                        )
                    )
                }
            }
        }

        PhotoScanParser.enrichWithLocalDictionary(results, localDictionary, wordbookNameMap)
    }

    private suspend fun recognizeLatinText(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { err ->
                    recognizer.close()
                    if (cont.isActive) cont.resumeWithException(err)
                }
        }

    private fun classifyRedInkAroundBox(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        box: Rect
    ): ScanSourceCategory? {
        val bh = box.height().coerceAtLeast(8)
        val innerLeft = box.left.coerceIn(0, imgW - 1)
        val innerTop = box.top.coerceIn(0, imgH - 1)
        val innerRight = box.right.coerceIn(innerLeft + 1, imgW)
        val innerBottom = box.bottom.coerceIn(innerTop + 1, imgH)

        val padX = (bh * 0.25f).toInt().coerceAtLeast(4)
        val padY = (bh * 0.45f).toInt().coerceAtLeast(6)
        val outerLeft = (innerLeft - padX).coerceAtLeast(0)
        val outerTop = (innerTop - padY).coerceAtLeast(0)
        val outerRight = (innerRight + padX).coerceAtMost(imgW)
        val outerBottom = (innerBottom + padY).coerceAtMost(imgH)

        val innerStats = sampleInkStats(pixels, imgW, innerLeft, innerTop, innerRight, innerBottom, null)
        val haloRedRatio = sampleRedRatio(pixels, imgW, outerLeft, outerTop, outerRight, outerBottom, box)

        // Filter out words accidentally recognized on a solid red book cover / background
        if (haloRedRatio > 0.65f) return null

        val underTop = (innerBottom - (bh * 0.10f).toInt()).coerceIn(0, imgH - 1)
        val underBottom = (innerBottom + (bh * 0.45f).toInt()).coerceIn(underTop + 1, imgH)
        val bottomRedRatio = sampleRedRatio(pixels, imgW, innerLeft, underTop, innerRight, underBottom, null)

        val topSideRedRatio = sampleRedRatio(pixels, imgW, outerLeft, outerTop, outerRight, innerBottom, box)

        return when {
            innerStats.redRatio >= 0.055f && innerStats.redRatio >= innerStats.darkRatio * 0.75f ->
                ScanSourceCategory.HANDWRITTEN
            bottomRedRatio >= 0.055f && bottomRedRatio >= topSideRedRatio * 1.4f ->
                ScanSourceCategory.UNDERLINED
            haloRedRatio >= 0.032f || innerStats.redRatio >= 0.04f ->
                ScanSourceCategory.CIRCLED
            else -> null
        }
    }

    private data class InkStats(val redRatio: Float, val darkRatio: Float)

    private fun sampleInkStats(
        pixels: IntArray,
        imgW: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        excludeInner: Rect?
    ): InkStats {
        var total = 0
        var red = 0
        var dark = 0
        val step = if ((right - left) * (bottom - top) > 12_000) 2 else 1
        var y = top
        while (y < bottom) {
            val rowOffset = y * imgW
            var x = left
            while (x < right) {
                if (excludeInner == null || !excludeInner.contains(x, y)) {
                    val c = pixels[rowOffset + x]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    total++
                    if (PhotoScanParser.isRedInkRgb(r, g, b)) red++
                    else if (PhotoScanParser.isDarkPrintRgb(r, g, b)) dark++
                }
                x += step
            }
            y += step
        }
        return if (total == 0) InkStats(0f, 0f)
        else InkStats(red.toFloat() / total.toFloat(), dark.toFloat() / total.toFloat())
    }

    private fun sampleRedRatio(
        pixels: IntArray,
        imgW: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        excludeInner: Rect?
    ): Float = sampleInkStats(pixels, imgW, left, top, right, bottom, excludeInner).redRatio

    private fun scaleDownIfNeeded(src: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide) return src
        val ratio = maxSide.toFloat() / longest.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}
