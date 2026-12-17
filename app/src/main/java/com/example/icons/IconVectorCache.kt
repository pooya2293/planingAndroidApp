package com.example.icons

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class CachedSvgRecord(
    val width: Float = 24f,
    val height: Float = 24f,
    val body: String
)

/**
 * Thread-safe in-memory + disk SVG vector cache so fetched Iconify icons
 * render immediately across the Analog Clock Canvas, Activity list, and Picker popup,
 * even when offline or after app restarts.
 */
object IconVectorCache {

    private val vectorMap = ConcurrentHashMap<String, IconVectorData>()
    private val rawRecordMap = ConcurrentHashMap<String, CachedSvgRecord>()
    private var cacheFile: File? = null
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapAdapter = moshi.adapter<Map<String, CachedSvgRecord>>(
        Types.newParameterizedType(Map::class.java, String::class.java, CachedSvgRecord::class.java)
    )

    /**
     * Compose snapshot counter bumped whenever new SVG geometry is cached,
     * triggering instant recomposition/redraw of any visible icon.
     */
    val revision = mutableIntStateOf(0)

    init {
        OfflineIconCatalog.bundledVectors.forEach { (id, data) ->
            vectorMap[id] = data
            OfflineIconCatalog.getRawBody(id)?.let { body ->
                rawRecordMap[id] = CachedSvgRecord(24f, 24f, body)
            }
        }
    }

    @Synchronized
    fun init(context: Context) {
        if (cacheFile != null) return
        val file = File(context.applicationContext.filesDir, "iconify_vectors_v1.json")
        cacheFile = file
        if (file.exists()) {
            runCatching {
                val json = file.readText()
                val loaded = mapAdapter.fromJson(json).orEmpty()
                loaded.forEach { (id, rec) ->
                    rawRecordMap.putIfAbsent(id, rec)
                    vectorMap.putIfAbsent(id, SvgBodyParser.parse(id, rec.width, rec.height, rec.body))
                }
                if (loaded.isNotEmpty()) {
                    revision.intValue += 1
                }
            }
        }
    }

    fun get(iconId: String): IconVectorData? {
        val cleanId = iconId.removePrefix("iconify:")
        return vectorMap[cleanId]
    }

    fun contains(iconId: String): Boolean {
        val cleanId = iconId.removePrefix("iconify:")
        return vectorMap.containsKey(cleanId)
    }

    fun putRaw(iconId: String, width: Float, height: Float, body: String) {
        val cleanId = iconId.removePrefix("iconify:")
        val parsed = SvgBodyParser.parse(cleanId, width, height, body)
        if (parsed.elements.isNotEmpty()) {
            vectorMap[cleanId] = parsed
            rawRecordMap[cleanId] = CachedSvgRecord(width, height, body)
            revision.intValue += 1
            persistAsyncSafe()
        }
    }

    private fun persistAsyncSafe() {
        val file = cacheFile ?: return
        runCatching {
            val snapshot = rawRecordMap.entries
                .take(250)
                .associate { it.key to it.value }
            file.writeText(mapAdapter.toJson(snapshot))
        }
    }
}
