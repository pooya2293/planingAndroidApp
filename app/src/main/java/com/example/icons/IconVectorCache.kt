package com.example.icons

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

data class CachedSvgRecord(
    val width: Float = 24f,
    val height: Float = 24f,
    val body: String
)

/**
 * Thread-safe in-memory + disk SVG vector cache so fetched Iconify icons
 * render immediately across the Analog Clock Canvas, Activity list, and Picker popup,
 * even when offline or after app restarts.
 *
 * User-selected/saved custom icons are pinned so browsing the catalog never evicts them.
 */
object IconVectorCache {

    private const val MAX_UNPINNED_ENTRIES = 250
    private const val VECTORS_FILE_NAME = "iconify_vectors_v1.json"
    private const val PINNED_FILE_NAME = "iconify_pinned_ids_v1.json"

    private val vectorMap = ConcurrentHashMap<String, IconVectorData>()
    private val rawRecordMap = ConcurrentHashMap<String, CachedSvgRecord>()
    private val pinnedIds = CopyOnWriteArraySet<String>()
    private val insertionOrder = LinkedHashMap<String, Unit>(128, 0.75f, true)
    private val orderLock = Any()
    private val fileLock = Any()
    private val diskExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "IconVectorCacheDisk").apply { isDaemon = true }
    }

    @Volatile
    private var cacheFile: File? = null

    @Volatile
    private var pinnedFile: File? = null

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapAdapter = moshi.adapter<Map<String, CachedSvgRecord>>(
        Types.newParameterizedType(Map::class.java, String::class.java, CachedSvgRecord::class.java)
    )
    private val listAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )

    /**
     * Compose snapshot counter bumped whenever new SVG geometry is cached,
     * triggering instant recomposition/redraw of any visible icon.
     */
    val revision = mutableIntStateOf(0)

    init {
        loadBundledVectors()
    }

    private fun loadBundledVectors() {
        OfflineIconCatalog.bundledVectors.forEach { (id, data) ->
            vectorMap[id] = data
            OfflineIconCatalog.getRawBody(id)?.let { body ->
                rawRecordMap[id] = CachedSvgRecord(24f, 24f, body)
            }
        }
    }

    @Synchronized
    fun init(context: Context) {
        val dir = context.applicationContext.filesDir
        val nextCacheFile = File(dir, VECTORS_FILE_NAME)
        val nextPinnedFile = File(dir, PINNED_FILE_NAME)
        if (cacheFile?.absolutePath == nextCacheFile.absolutePath) return
        cacheFile = nextCacheFile
        pinnedFile = nextPinnedFile
        loadFromDiskLocked(nextCacheFile, nextPinnedFile)
    }

    private fun loadFromDiskLocked(vFile: File, pFile: File) {
        var changed = false
        synchronized(fileLock) {
            if (pFile.exists()) {
                runCatching {
                    val loadedPins = listAdapter.fromJson(pFile.readText()).orEmpty()
                    loadedPins.forEach { rawId ->
                        val cleanId = rawId.removePrefix("iconify:").trim()
                        if (cleanId.isNotEmpty() && pinnedIds.add(cleanId)) {
                            changed = true
                        }
                    }
                }
            }
            if (vFile.exists()) {
                runCatching {
                    val loaded = mapAdapter.fromJson(vFile.readText()).orEmpty()
                    loaded.forEach { (rawId, rec) ->
                        val id = rawId.removePrefix("iconify:").trim()
                        if (id.isNotEmpty()) {
                            rawRecordMap.putIfAbsent(id, rec)
                            vectorMap.putIfAbsent(id, SvgBodyParser.parse(id, rec.width, rec.height, rec.body))
                            synchronized(orderLock) { insertionOrder[id] = Unit }
                            changed = true
                        }
                    }
                }
            }
        }
        if (changed) {
            revision.intValue += 1
        }
    }

    fun get(iconId: String): IconVectorData? {
        val cleanId = iconId.removePrefix("iconify:")
        val hit = vectorMap[cleanId]
        if (hit != null) {
            synchronized(orderLock) { insertionOrder[cleanId] = Unit }
        }
        return hit
    }

    fun contains(iconId: String): Boolean {
        val cleanId = iconId.removePrefix("iconify:")
        return vectorMap.containsKey(cleanId)
    }

    fun isPinned(iconId: String): Boolean {
        val cleanId = iconId.removePrefix("iconify:")
        return pinnedIds.contains(cleanId)
    }

    fun pin(iconId: String) {
        val cleanId = iconId.removePrefix("iconify:").trim()
        if (cleanId.isEmpty() || !cleanId.contains(':')) return
        if (pinnedIds.add(cleanId)) {
            schedulePersist(includeVectors = rawRecordMap.containsKey(cleanId), includePins = true)
        }
    }

    fun getPinnedIds(): Set<String> = pinnedIds.toSet()

    fun putRaw(iconId: String, width: Float, height: Float, body: String, pin: Boolean = false) {
        val cleanId = iconId.removePrefix("iconify:").trim()
        if (cleanId.isEmpty()) return
        val parsed = SvgBodyParser.parse(cleanId, width, height, body)
        if (parsed.elements.isNotEmpty()) {
            vectorMap[cleanId] = parsed
            rawRecordMap[cleanId] = CachedSvgRecord(width, height, body)
            synchronized(orderLock) { insertionOrder[cleanId] = Unit }
            val newlyPinned = if (pin) pinnedIds.add(cleanId) else false
            revision.intValue += 1
            schedulePersist(includeVectors = true, includePins = newlyPinned)
        }
    }

    /**
     * Persists all currently queued writes synchronously on the disk writer thread.
     * Useful in tests and before process teardown checks.
     */
    fun flushToDisk() {
        val vFile = cacheFile
        val pFile = pinnedFile
        if (vFile == null && pFile == null) return
        runCatching {
            diskExecutor.submit {
                writeSnapshot(vFile, pFile, includeVectors = true, includePins = true)
            }.get()
        }
    }

    /**
     * Clears in-memory cache state and reloads from [context]'s files directory.
     * Intended strictly for unit/Robolectric tests simulating an app restart.
     */
    @Synchronized
    fun reloadFromDiskForTest(context: Context) {
        flushToDisk()
        vectorMap.clear()
        rawRecordMap.clear()
        pinnedIds.clear()
        synchronized(orderLock) { insertionOrder.clear() }
        loadBundledVectors()
        val dir = context.applicationContext.filesDir
        val nextCacheFile = File(dir, VECTORS_FILE_NAME)
        val nextPinnedFile = File(dir, PINNED_FILE_NAME)
        cacheFile = nextCacheFile
        pinnedFile = nextPinnedFile
        loadFromDiskLocked(nextCacheFile, nextPinnedFile)
    }

    private fun schedulePersist(includeVectors: Boolean, includePins: Boolean) {
        val vFile = cacheFile
        val pFile = pinnedFile
        if (vFile == null && pFile == null) return
        runCatching {
            diskExecutor.execute {
                writeSnapshot(vFile, pFile, includeVectors, includePins)
            }
        }
    }

    private fun buildVectorSnapshot(): Map<String, CachedSvgRecord> {
        val snapshot = LinkedHashMap<String, CachedSvgRecord>()
        // 1. Always preserve every pinned (user-selected/saved) icon vector.
        for (id in pinnedIds) {
            rawRecordMap[id]?.let { snapshot[id] = it }
        }
        // 2. Always preserve bundled catalog vectors.
        for (id in OfflineIconCatalog.bundledVectors.keys) {
            rawRecordMap[id]?.let { snapshot[id] = it }
        }
        // 3. Keep up to MAX_UNPINNED_ENTRIES most-recently-used unpinned browse vectors.
        val recentUnpinned = synchronized(orderLock) {
            insertionOrder.keys.toList().asReversed()
        }
        var unpinnedCount = 0
        for (id in recentUnpinned) {
            if (unpinnedCount >= MAX_UNPINNED_ENTRIES) break
            if (!snapshot.containsKey(id)) {
                val rec = rawRecordMap[id] ?: continue
                snapshot[id] = rec
                unpinnedCount++
            }
        }
        // Include any unpinned raw entries not yet recorded in insertionOrder up to cap.
        if (unpinnedCount < MAX_UNPINNED_ENTRIES) {
            for ((id, rec) in rawRecordMap) {
                if (unpinnedCount >= MAX_UNPINNED_ENTRIES) break
                if (!snapshot.containsKey(id)) {
                    snapshot[id] = rec
                    unpinnedCount++
                }
            }
        }
        return snapshot
    }

    private fun writeSnapshot(
        vFile: File?,
        pFile: File?,
        includeVectors: Boolean,
        includePins: Boolean
    ) {
        synchronized(fileLock) {
            if (includePins && pFile != null) {
                writeAtomic(pFile, listAdapter.toJson(pinnedIds.toList().sorted()))
            }
            if (includeVectors && vFile != null) {
                writeAtomic(vFile, mapAdapter.toJson(buildVectorSnapshot()))
            }
        }
    }

    private fun writeAtomic(target: File, content: String) {
        runCatching {
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, "${target.name}.tmp")
            temp.writeText(content)
            if (!temp.renameTo(target)) {
                target.writeText(content)
                temp.delete()
            }
        }
    }
}
