package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Base64
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

enum class PpCategory(val label: String) {
    MALE("Male"),
    FEMALE("Female"),
    NATURE("Nature")
}

data class PreparedPpPhoto(
    val category: PpCategory,
    val slotNumber: Int,
    val totalPoolSize: Int,
    val file: File,
    val base64Jpeg: String,
    val sourceLabel: String
)

object ProfilePicturePool {

    const val POOL_SIZE = 1000

    private const val PREFS_NAME = "rc_pp_pool_state"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Synchronized
    private fun nextSlotFor(context: Context, category: PpCategory): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "cursor_${category.name}"
        val current = prefs.getInt(key, 0)
        val next = (current + 1) % POOL_SIZE
        prefs.edit().putInt(key, next).apply()
        return current % POOL_SIZE
    }

    suspend fun acquirePhoto(
        context: Context,
        category: PpCategory
    ): PreparedPpPhoto = withContext(Dispatchers.IO) {
        val slot = nextSlotFor(context, category)
        val candidateUrls = buildCandidateUrls(category, slot)

        var decodedBitmap: Bitmap? = null
        var usedSource = "Bundled"

        for ((label, urlOrResolver) in candidateUrls) {
            val bytes = runCatching {
                val targetUrl = if (urlOrResolver.startsWith("randomuser-api:")) {
                    val gender = urlOrResolver.removePrefix("randomuser-api:")
                    resolveRandomUserPortraitUrl(gender, slot)
                } else {
                    urlOrResolver
                }
                if (targetUrl.isNullOrBlank()) null else downloadImageBytes(targetUrl)
            }.getOrNull()

            if (bytes != null && bytes.size >= 3_000) {
                val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                if (bmp != null && bmp.width >= 96 && bmp.height >= 96) {
                    decodedBitmap = bmp
                    usedSource = label
                    break
                }
            }
        }

        if (decodedBitmap == null) {
            decodedBitmap = loadBundledVariationBitmap(context, category, slot)
            usedSource = "Offline Fallback"
        }

        val normalized = normalizeSquareJpegBitmap(decodedBitmap, targetSize = 720)
        if (decodedBitmap !== normalized) {
            decodedBitmap.recycle()
        }

        val baos = ByteArrayOutputStream()
        normalized.compress(Bitmap.CompressFormat.JPEG, 92, baos)
        val jpegBytes = baos.toByteArray()
        normalized.recycle()

        val outDir = File(context.cacheDir, "pp_uploads").apply { mkdirs() }
        // Clean stale temp files older than 30 mins
        val cutoff = System.currentTimeMillis() - 30 * 60 * 1000L
        outDir.listFiles()?.forEach { old ->
            if (old.lastModified() < cutoff) {
                runCatching { old.delete() }
            }
        }
        val outFile = File(outDir, "pp_${category.name.lowercase()}_${slot + 1}_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { it.write(jpegBytes) }

        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        PreparedPpPhoto(
            category = category,
            slotNumber = slot + 1,
            totalPoolSize = POOL_SIZE,
            file = outFile,
            base64Jpeg = b64,
            sourceLabel = usedSource
        )
    }

    private fun buildCandidateUrls(category: PpCategory, slot: Int): List<Pair<String, String>> {
        val lock = slot + 1
        return when (category) {
            PpCategory.MALE -> when {
                slot < 79 -> listOf(
                    "Avatar HD" to "https://xsgames.co/randomusers/assets/avatars/male/$slot.jpg",
                    "Flickr Portrait" to "https://loremflickr.com/720/720/man,portrait/all?lock=$lock",
                    "RandomUser" to "randomuser-api:male",
                    "Portrait CDN" to "https://randomuser.me/api/portraits/men/${slot % 100}.jpg"
                )
                slot < 700 -> listOf(
                    "Flickr Portrait" to "https://loremflickr.com/720/720/man,portrait/all?lock=$lock",
                    "RandomUser" to "randomuser-api:male",
                    "Avatar HD" to "https://xsgames.co/randomusers/assets/avatars/male/${slot % 79}.jpg",
                    "Portrait CDN" to "https://randomuser.me/api/portraits/men/${slot % 100}.jpg"
                )
                else -> listOf(
                    "RandomUser" to "randomuser-api:male",
                    "Flickr Portrait" to "https://loremflickr.com/720/720/man,portrait/all?lock=$lock",
                    "Avatar HD" to "https://xsgames.co/randomusers/assets/avatars/male/${slot % 79}.jpg",
                    "Portrait CDN" to "https://randomuser.me/api/portraits/men/${slot % 100}.jpg"
                )
            }
            PpCategory.FEMALE -> when {
                slot < 78 -> listOf(
                    "Avatar HD" to "https://xsgames.co/randomusers/assets/avatars/female/$slot.jpg",
                    "Flickr Portrait" to "https://loremflickr.com/720/720/woman,portrait/all?lock=$lock",
                    "RandomUser" to "randomuser-api:female",
                    "Portrait CDN" to "https://randomuser.me/api/portraits/women/${slot % 100}.jpg"
                )
                slot < 700 -> listOf(
                    "Flickr Portrait" to "https://loremflickr.com/720/720/woman,portrait/all?lock=$lock",
                    "RandomUser" to "randomuser-api:female",
                    "Avatar HD" to "https://xsgames.co/randomusers/assets/avatars/female/${slot % 78}.jpg",
                    "Portrait CDN" to "https://randomuser.me/api/portraits/women/${slot % 100}.jpg"
                )
                else -> listOf(
                    "RandomUser" to "randomuser-api:female",
                    "Flickr Portrait" to "https://loremflickr.com/720/720/woman,portrait/all?lock=$lock",
                    "Avatar HD" to "https://xsgames.co/randomusers/assets/avatars/female/${slot % 78}.jpg",
                    "Portrait CDN" to "https://randomuser.me/api/portraits/women/${slot % 100}.jpg"
                )
            }
            PpCategory.NATURE -> listOf(
                "Nature HD" to "https://loremflickr.com/800/800/nature,landscape,mountain/all?lock=$lock",
                "Nature Photo" to "https://picsum.photos/seed/rc_nature_${lock}/800/800.jpg"
            )
        }
    }

    private fun resolveRandomUserPortraitUrl(gender: String, slot: Int): String? {
        val req = Request.Builder()
            .url("https://randomuser.me/api/?gender=$gender&inc=picture&noinfo&seed=rc_${gender}_$slot")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return null
            val root = JSONObject(body)
            val arr = root.optJSONArray("results") ?: return null
            val first = arr.optJSONObject(0) ?: return null
            val pic = first.optJSONObject("picture") ?: return null
            return pic.optString("large").ifBlank { pic.optString("medium") }.takeIf { it.isNotBlank() }
        }
    }

    private fun downloadImageBytes(url: String): ByteArray? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .header("Accept", "image/jpeg,image/png,image/webp,image/*,*/*;q=0.8")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.isNotBlank() && !contentType.startsWith("image/") && !contentType.contains("octet-stream")) {
                return null
            }
            val bytes = resp.body?.bytes() ?: return null
            if (bytes.size > 8 * 1024 * 1024) return null
            return bytes
        }
    }

    private fun loadBundledVariationBitmap(context: Context, category: PpCategory, slot: Int): Bitmap {
        val resId = when (category) {
            PpCategory.MALE -> R.drawable.img_pp_male
            PpCategory.FEMALE -> R.drawable.img_pp_female
            PpCategory.NATURE -> R.drawable.img_pp_nature
        }
        val base = BitmapFactory.decodeResource(context.resources, resId)
        val cropRatio = 0.86f + ((slot % 14) * 0.01f)
        val cropW = (base.width * cropRatio).toInt().coerceIn(1, base.width)
        val cropH = (base.height * cropRatio).toInt().coerceIn(1, base.height)
        val maxDx = (base.width - cropW).coerceAtLeast(0)
        val maxDy = (base.height - cropH).coerceAtLeast(0)
        val dx = if (maxDx > 0) ((slot * 7) % (maxDx + 1)) else 0
        val dy = if (maxDy > 0) ((slot * 11) % (maxDy + 1)) else 0

        val matrix = Matrix()
        if (slot % 2 == 1) {
            matrix.postScale(-1f, 1f, cropW / 2f, cropH / 2f)
        }
        val cropped = Bitmap.createBitmap(base, dx, dy, cropW, cropH, matrix, true)
        if (cropped !== base) base.recycle()

        val out = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val brightness = ((slot % 11) - 5) * 2.5f
        val cm = ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, brightness,
                0f, 1f, 0f, 0f, brightness,
                0f, 0f, 1f, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(cropped, 0f, 0f, paint)
        cropped.recycle()
        return out
    }

    private fun normalizeSquareJpegBitmap(source: Bitmap, targetSize: Int): Bitmap {
        val side = minOf(source.width, source.height).coerceAtLeast(1)
        val xOff = ((source.width - side) / 2).coerceAtLeast(0)
        val yOff = ((source.height - side) / 2).coerceAtLeast(0)
        val square = if (source.width == side && source.height == side) {
            source
        } else {
            Bitmap.createBitmap(source, xOff, yOff, side, side)
        }
        val finalBitmap = if (square.width == targetSize && square.height == targetSize) {
            square
        } else {
            Bitmap.createScaledBitmap(square, targetSize, targetSize, true)
        }
        if (square !== source && square !== finalBitmap) {
            square.recycle()
        }
        return finalBitmap
    }
}
