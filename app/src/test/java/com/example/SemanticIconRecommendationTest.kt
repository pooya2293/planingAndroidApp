package com.example

import com.example.data.model.BlockIcon
import com.example.icons.CachedSvgRecord
import com.example.icons.CandidateIcon
import com.example.icons.DetectedLanguage
import com.example.icons.IconDeduplicator
import com.example.icons.IconRemoteDataSource
import com.example.icons.IconSearchRepository
import com.example.icons.IconVectorCache
import com.example.icons.LanguageDetector
import com.example.icons.PersianTextNormalizer
import com.example.icons.SemanticGroupResolver
import com.example.icons.SvgBodyParser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeIconRemoteDataSource(
    private val responsesByKeyword: Map<String, List<String>> = emptyMap()
) : IconRemoteDataSource {
    var searchCallCount = 0

    override suspend fun search(keyword: String, limit: Int): List<String> {
        searchCallCount++
        return responsesByKeyword[keyword.lowercase()].orEmpty().take(limit)
    }

    override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> {
        return names.associate { name ->
            "$prefix:$name" to CachedSvgRecord(
                width = 24f,
                height = 24f,
                body = """<path fill="none" stroke="currentColor" stroke-width="2" d="M4 12h16"/>"""
            )
        }
    }
}

class SemanticIconRecommendationTest {

    @Test
    fun languageDetection_identifiesPersianEnglishAndMixedCleanly() {
        assertEquals(DetectedLanguage.PERSIAN, LanguageDetector.detectLanguage("مطالعه"))
        assertEquals(DetectedLanguage.PERSIAN, LanguageDetector.detectLanguage("برنامه نویسی"))
        assertEquals(DetectedLanguage.ENGLISH, LanguageDetector.detectLanguage("Reading"))
        assertEquals(DetectedLanguage.ENGLISH, LanguageDetector.detectLanguage("Coffee break"))
        assertEquals(DetectedLanguage.MIXED, LanguageDetector.detectLanguage("مطالعه Kotlin"))
    }

    @Test
    fun pipelineIsolation_englishSkipsPersianLayer_persianRunsPersianLayer_mixedRunsBoth() {
        val resolver = SemanticGroupResolver()

        val eng = resolver.resolve("Reading")
        assertEquals(DetectedLanguage.ENGLISH, eng.detectedLanguage)
        assertTrue(eng.englishPipelineExecuted)
        assertFalse(eng.persianPipelineExecuted)

        val per = resolver.resolve("مطالعه")
        assertEquals(DetectedLanguage.PERSIAN, per.detectedLanguage)
        assertTrue(per.persianPipelineExecuted)
        assertFalse(per.englishPipelineExecuted)

        val mixed = resolver.resolve("ورزش Cardio")
        assertEquals(DetectedLanguage.MIXED, mixed.detectedLanguage)
        assertTrue(mixed.persianPipelineExecuted)
        assertTrue(mixed.englishPipelineExecuted)
    }

    @Test
    fun persianNormalizer_normalizesArabicVariantsAndZwnj() {
        val arabicKafYeh = PersianTextNormalizer.normalize("برنامه‌نويسي كود")
        val persianStandard = PersianTextNormalizer.normalize("برنامه نویسی کود")
        assertEquals(persianStandard, arabicKafYeh)

        val tokens = PersianTextNormalizer.tokenizeWithCompounds(PersianTextNormalizer.normalize("برنامه‌نویسی"))
        assertTrue(tokens.contains("برنامه نویسی"))
        assertTrue(tokens.contains("برنامهنویسی"))
    }

    @Test
    fun deduplicator_mergesVisualStyleVariantsIntoSingleRepresentative() {
        val candidates = listOf(
            CandidateIcon("mdi:home-outline", "mdi", "home-outline", "home"),
            CandidateIcon("mdi:home-filled", "mdi", "home-filled", "home"),
            CandidateIcon("material-symbols-light:home-rounded", "material-symbols-light", "home-rounded", "home"),
            CandidateIcon("mdi:home-2", "mdi", "home-2", "home"),
            CandidateIcon("lucide:home", "lucide", "home", "home"),
            CandidateIcon("mdi:heart-outline", "mdi", "heart-outline", "heart"),
            CandidateIcon("mdi:heart-filled", "mdi", "heart-filled", "heart"),
            CandidateIcon("lucide:heart", "lucide", "heart", "heart"),
            CandidateIcon("mdi:book-outline", "mdi", "book-outline", "book"),
            CandidateIcon("lucide:book", "lucide", "book", "book"),
            CandidateIcon("lucide:book-open", "lucide", "book-open", "open-book")
        )

        val groups = IconDeduplicator.deduplicate(candidates)
        val roots = groups.map { it.semanticRoot }

        assertEquals(1, roots.count { it == "home" })
        assertEquals(1, roots.count { it == "heart" })
        assertEquals(1, roots.count { it == "book" })
        assertEquals(1, roots.count { it == "open-book" })

        val homeRep = groups.first { it.semanticRoot == "home" }.representative
        assertEquals("lucide:home", homeRep.fullId)
    }

    @Test
    fun acceptanceScenarios_persianAndEnglishInputsProduceExpectedUniqueConceptsMaxSix() = runTest {
        val noisyRemote = FakeIconRemoteDataSource(
            mapOf(
                "book" to listOf("lucide:book", "mdi:book-outline", "mdi:book-filled", "tabler:book-2"),
                "book-open" to listOf("lucide:book-open", "mdi:book-open-outline"),
                "graduation-cap" to listOf("lucide:graduation-cap", "mdi:school-outline"),
                "notebook" to listOf("lucide:notebook", "tabler:notebook"),
                "library" to listOf("lucide:library"),
                "pencil" to listOf("lucide:pencil", "mdi:pencil-outline"),
                "reading" to listOf("lucide:book", "lucide:book-open"),
                "dumbbell" to listOf("lucide:dumbbell", "mdi:dumbbell"),
                "run" to listOf("tabler:run", "mdi:run"),
                "heart-pulse" to listOf("lucide:heart-pulse"),
                "shoe" to listOf("tabler:shoe"),
                "activity" to listOf("lucide:activity"),
                "barbell" to listOf("tabler:barbell"),
                "home" to listOf("lucide:home", "mdi:home-outline", "mdi:home-filled", "mdi:home-rounded", "mdi:home-2"),
                "sofa" to listOf("lucide:sofa"),
                "bed" to listOf("lucide:bed"),
                "lamp" to listOf("lucide:lamp"),
                "broom" to listOf("tabler:broom"),
                "users" to listOf("lucide:users"),
                "coffee" to listOf("lucide:coffee", "mdi:coffee-outline", "mdi:coffee"),
                "mug" to listOf("tabler:mug"),
                "cup-soda" to listOf("lucide:cup-soda"),
                "store" to listOf("lucide:store"),
                "tea" to listOf("tabler:teapot"),
                "code" to listOf("lucide:code", "lucide:code-2"),
                "laptop" to listOf("lucide:laptop"),
                "terminal" to listOf("lucide:terminal"),
                "bug" to listOf("lucide:bug"),
                "database" to listOf("lucide:database"),
                "keyboard" to listOf("lucide:keyboard"),
                "footprints" to listOf("lucide:footprints")
            )
        )
        val repo = IconSearchRepository(remoteDataSource = noisyRemote)

        suspend fun checkScenario(
            query: String,
            expectedLabels: Set<String>,
            maxCount: Int = 6
        ) {
            val out = repo.recommend(query)
            val labels = out.recommendations.map { it.conceptLabel }
            val roots = out.recommendations.map { it.conceptRoot }
            assertTrue("Expected <= $maxCount for $query, got ${labels.size}", labels.size <= maxCount)
            assertEquals("Duplicate concept roots in $query: $roots", roots.distinct().size, roots.size)
            assertTrue(
                "Expected $expectedLabels for '$query', got $labels",
                expectedLabels.all { exp -> labels.any { it.equals(exp, ignoreCase = true) } }
            )
        }

        // 1. مطالعه -> Book, Open Book, Education, Notebook, Library, Pencil
        checkScenario("مطالعه", setOf("Book", "Open Book", "Education", "Notebook", "Library", "Pencil"))
        // 2. ورزش -> Dumbbell, Running, Heart Pulse, Sneakers, Fitness, Weightlifting
        checkScenario("ورزش", setOf("Dumbbell", "Running", "Heart Pulse", "Sneakers", "Fitness", "Weightlifting"))
        // 3. خانه -> Home, Sofa, Bed, Lamp, Cleaning, Family
        checkScenario("خانه", setOf("Home", "Sofa", "Bed", "Lamp", "Cleaning", "Family"))
        // 4. قهوه -> Coffee, Mug, Cup, Cafe, Hot Beverage
        checkScenario("قهوه", setOf("Coffee", "Mug", "Cup", "Cafe", "Hot Beverage"))
        // 5. برنامه نویسی -> Code, Laptop, Terminal, Bug, Database, Keyboard
        checkScenario("برنامه نویسی", setOf("Code", "Laptop", "Terminal", "Bug", "Database", "Keyboard"))
        // 6. Reading -> Book, Open Book, Education, Notebook, Library, Pencil
        checkScenario("Reading", setOf("Book", "Open Book", "Education", "Notebook", "Library", "Pencil"))
        // 7. Running -> Running, Sneakers, Footprints, Fitness, Heart Pulse
        checkScenario("Running", setOf("Running", "Sneakers", "Footprints", "Fitness", "Heart Pulse"))
        // 8. Coffee -> Coffee, Mug, Cup, Cafe, Hot Beverage
        checkScenario("Coffee", setOf("Coffee", "Mug", "Cup", "Cafe", "Hot Beverage"))
    }

    @Test
    fun cacheAndOfflineFallback_returnValidRenderableVectorsWithoutNetwork() = runTest {
        val offlineRemote = FakeIconRemoteDataSource(emptyMap())
        val repo = IconSearchRepository(remoteDataSource = offlineRemote)

        val first = repo.recommend("مطالعه")
        assertTrue(first.isOfflineFallback)
        assertEquals(6, first.recommendations.size)
        first.recommendations.forEach { rec ->
            assertNotNull("Missing bundled offline vector for ${rec.fullId}", IconVectorCache.get(rec.fullId))
        }
        val callsAfterFirst = offlineRemote.searchCallCount

        val cached = repo.recommend("مطالعه")
        assertTrue(cached.fromCache)
        assertEquals(first.recommendations, cached.recommendations)
        assertEquals(callsAfterFirst, offlineRemote.searchCallCount)
    }

    @Test
    fun blockIconSerializationAndSvgParser_workCleanly() {
        val icon = BlockIcon.iconify("lucide:book-open")
        assertEquals("iconify:lucide:book-open", icon.key)
        assertEquals("lucide:book-open", icon.iconifyId)
        assertEquals(icon, BlockIcon.fromKey("iconify:lucide:book-open"))

        val parsed = SvgBodyParser.parse(
            iconId = "lucide:database",
            width = 24f,
            height = 24f,
            body = """<g fill="none" stroke="currentColor" stroke-width="2"><ellipse cx="12" cy="5" rx="9" ry="3"/><path d="M3 5v14"/></g>"""
        )
        assertEquals(2, parsed.elements.size)
    }

    @Test
    fun browseIcons_supportsOnlineCatalogPaginationCachingAndBilingualPartialSearch() = runTest {
        val lucideCatalog = (1..60).map { "lucide:icon-$it" } + listOf("lucide:coffee", "lucide:book", "lucide:book-open")
        var collectionFetches = 0
        var pageSearches = 0

        val remote = object : IconRemoteDataSource {
            override suspend fun search(keyword: String, limit: Int): List<String> = emptyList()

            override suspend fun fetchCollectionIcons(prefix: String): Result<List<String>> {
                collectionFetches++
                return if (prefix == "lucide") Result.success(lucideCatalog) else Result.success(emptyList())
            }

            override suspend fun searchPage(keyword: String, limit: Int, start: Int): Result<com.example.icons.IconSearchPage> {
                pageSearches++
                val q = keyword.lowercase()
                val matches = (1..60).map { "lucide:$q-item-$it" }
                val slice = if (start >= matches.size) emptyList() else matches.drop(start).take(limit)
                return Result.success(com.example.icons.IconSearchPage(slice, matches.size, start, limit))
            }

            override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> {
                return names.associate { name ->
                    "$prefix:$name" to CachedSvgRecord(24f, 24f, """<path d="M4 12h16"/>""")
                }
            }
        }

        val repo = IconSearchRepository(remoteDataSource = remote)

        // 1. Initial catalog load & pagination
        val page1 = repo.browseIcons("", offset = 0, pageSize = 48)
        assertFalse(page1.isError)
        assertEquals(48, page1.items.size)
        assertTrue(page1.hasMore)
        assertEquals(48, page1.nextOffset)
        assertEquals(1, collectionFetches)

        val page2 = repo.browseIcons("", offset = page1.nextOffset!!, pageSize = 48)
        assertFalse(page2.isError)
        assertEquals(15, page2.items.size)
        assertFalse(page2.fromCache)

        // Repeating page1 uses cache with no extra network call
        val cachedPage1 = repo.browseIcons("", offset = 0, pageSize = 48)
        assertTrue(cachedPage1.fromCache)
        assertEquals(page1.items, cachedPage1.items)

        // 2. Partial English search + pagination
        val searchP1 = repo.browseIcons("coff", offset = 0, pageSize = 48)
        assertFalse(searchP1.isError)
        assertTrue(searchP1.items.any { it.fullId == "lucide:coffee" })
        assertTrue(searchP1.hasMore)

        val searchP2 = repo.browseIcons("coff", offset = searchP1.nextOffset!!, pageSize = 48)
        assertFalse(searchP2.isError)
        assertEquals(12, searchP2.items.size)
        assertFalse(searchP2.hasMore)

        val callsBeforeRepeat = pageSearches
        val cachedSearchP1 = repo.browseIcons("coff", offset = 0, pageSize = 48)
        assertTrue(cachedSearchP1.fromCache)
        assertEquals(callsBeforeRepeat, pageSearches)

        // 3. Partial Persian search ("مطال" -> "مطالعه" -> "book")
        val persianSearch = repo.browseIcons("مطال", offset = 0, pageSize = 48)
        assertFalse(persianSearch.isError)
        assertTrue(persianSearch.items.isNotEmpty())

        // 4. Unknown Persian query returns clean empty state
        val unknownPersian = repo.browseIcons("ژژژژژ", offset = 0, pageSize = 48)
        assertFalse(unknownPersian.isError)
        assertTrue(unknownPersian.items.isEmpty())
    }
}
