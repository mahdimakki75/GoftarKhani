package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.AnnotationAnchorEngine
import com.example.data.backup.BackupManager
import com.example.data.cloud.CloudAiArchiveRecord
import com.example.data.cloud.CloudMessageStateRecord
import com.example.data.db.AnchorStatus
import com.example.data.db.AnnotationKind
import com.example.data.db.AnnotationSection
import com.example.data.db.AppDatabase
import com.example.data.db.ContentStatus
import com.example.data.db.HighlightColor
import com.example.data.db.SavedAiQaEntity
import com.example.data.network.NetworkFetchResult
import com.example.data.network.RahbarNetworkClient
import com.example.data.sync.ArchiveRepository
import com.example.data.sync.SyncCoordinator
import com.example.data.sync.SyncPhase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncRepositoryAndBackupRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: ArchiveRepository
    private lateinit var backupManager: BackupManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = AppDatabase.createInMemory(context)
        repository = ArchiveRepository(db)
        backupManager = BackupManager(repository)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private class FakeNetworkClient(
        val handler: (url: String, etag: String?, lastMod: String?) -> NetworkFetchResult
    ) : RahbarNetworkClient {
        val requestCounts = mutableMapOf<String, Int>()
        override suspend fun fetchPage(url: String, etag: String?, lastModified: String?): NetworkFetchResult {
            requestCounts[url] = (requestCounts[url] ?: 0) + 1
            return handler(url, etag, lastModified)
        }
    }

    private fun archiveHtml(vararg items: Triple<String, String, String>): String {
        val body = items.joinToString("\n") { (cid, date, title) ->
            """
            <div class="archive-news-item">
              <a href="/speech?cid=$cid">
                <div class="archive-news-item-title">$title</div>
                <div class="archive-news-item-create-date">$date</div>
              </a>
            </div>
            """.trimIndent()
        }
        return "<html><body>$body</body></html>"
    }

    private fun detailHtml(date: String, title: String, body: String): String = """
        <html><body>
          <div class="content-printable">
            <h1 class="nopic-top-title">$title</h1>
            <div class="nopic-content-date">$date</div>
            <div class="content-view-text"><p>$body</p></div>
          </div>
        </body></html>
    """.trimIndent()

    @Test
    fun `persian branding and creator attribution strings match exact specification`() {
        assertEquals("گفتارخوانی", context.getString(R.string.app_name))
        assertEquals("بسم‌الله بگو و وارد برنامه شو", context.getString(R.string.welcome_enter_button))
        assertEquals("ساخته‌شده توسط واحد گفتارخوانی", context.getString(R.string.creator_line_1))
        assertEquals("واحد خوانش منویات امامین انقلاب", context.getString(R.string.creator_line_2))
        assertEquals("مجموعه امام هادی علیه‌السلام زنجان", context.getString(R.string.creator_line_3))
    }

    // Criterion 4: 3 consecutive syncs produce zero duplicates, same-date & older-date handled, unchanged skipped
    @Test
    fun `criterion 4 - idempotent syncs avoid duplicates and skip unchanged full texts`() = runTest {
        var includeOlderAndSameDate = false
        val fakeNet = FakeNetworkClient { url, _, _ ->
            when {
                url == "https://rahbar.ir/messages" -> {
                    val items = mutableListOf(
                        Triple("2727", "۱۴۰۵/۰۹/۲۸", "پیام اول")
                    )
                    if (includeOlderAndSameDate) {
                        items.add(Triple("2726", "۱۴۰۵/۰۹/۲۸", "پیام دوم هم‌تاریخ"))
                        items.add(Triple("201", "۱۴۰۴/۱۲/۲۹", "پیام نوروزی سال ۱۴۰۵"))
                    }
                    NetworkFetchResult.Success(url, archiveHtml(*items.toTypedArray()), "\"e1\"", null)
                }
                url.contains("cid=2727") -> NetworkFetchResult.Success(
                    url,
                    detailHtml("۱۴۰۵/۰۹/۲۸", "پیام اول", "این متن کامل و معتبر برای پیام نخست است که طولانی است."),
                    null, null
                )
                url.contains("cid=2726") -> NetworkFetchResult.Success(
                    url,
                    detailHtml("۱۴۰۵/۰۹/۲۸", "پیام دوم هم‌تاریخ", "این متن کامل و معتبر برای پیام دوم هم‌تاریخ است."),
                    null, null
                )
                url.contains("cid=201") -> NetworkFetchResult.Success(
                    url,
                    detailHtml("۱۴۰۴/۱۲/۲۹", "پیام نوروزی سال ۱۴۰۵", "این متن کامل و معتبر پیام نوروزی با تاریخ زمستان است."),
                    null, null
                )
                else -> NetworkFetchResult.Error("یافت نشد", "404", false, 404)
            }
        }

        val coordinator = SyncCoordinator(
            repository = repository,
            networkClient = fakeNet,
            isNetworkAvailable = { true },
            scheduleBackgroundContinuation = {},
            startDelayMs = 0L
        )

        // 3 consecutive syncs with same input
        coordinator.runSync()
        coordinator.runSync()
        coordinator.runSync()

        assertEquals(1, repository.getAllMessages().size)
        // Unchanged detail page MUST only have been fetched once!
        assertEquals(1, fakeNet.requestCounts["https://rahbar.ir/speech?cid=2727"])

        // Now add same-date + older-date messages
        includeOlderAndSameDate = true
        coordinator.runSync()

        val all = repository.getAllMessages()
        assertEquals(3, all.size)
        assertEquals(1, fakeNet.requestCounts["https://rahbar.ir/speech?cid=2727"]) // still not re-downloaded!

        val folders = repository.observeSeasonFolders().first()
        val autumn1405 = folders.first { it.jalaliYear == 1405 && it.seasonCode == 3 }
        val winter1404 = folders.first { it.jalaliYear == 1404 && it.seasonCode == 4 }
        assertEquals(2, autumn1405.totalCount)
        assertEquals(1, winter1404.totalCount)
    }

    // Criterion 5: 304 continues pending queue, 429 pauses gracefully, 200 invalid HTML preserves data
    @Test
    fun `criterion 5 - 304 drains queue, 429 pauses, and invalid 200 keeps existing archive safe`() = runTest {
        var online = true
        var failDetail2726 = true
        var mode = "NORMAL"

        val fakeNet = FakeNetworkClient { url, _, _ ->
            when (mode) {
                "INVALID_200" -> NetworkFetchResult.Success(url, "<html><body>خطای قالب</body></html>", null, null)
                "RATE_LIMIT" -> NetworkFetchResult.RateLimited(429, 30, "محدودیت نرخ")
                "LIST_304" -> {
                    if (url == "https://rahbar.ir/messages") {
                        NetworkFetchResult.NotModified(url, "\"v1\"", null)
                    } else if (url.contains("cid=2726")) {
                        NetworkFetchResult.Success(
                            url,
                            detailHtml("۱۴۰۵/۰۹/۲۸", "پیام دوم", "متن کامل پیام دوم پس از پاسخ ۳۰۴ فهرست دریافت شد."),
                            null, null
                        )
                    } else NetworkFetchResult.NotModified(url, null, null)
                }
                else -> {
                    if (url == "https://rahbar.ir/messages") {
                        NetworkFetchResult.Success(
                            url,
                            archiveHtml(
                                Triple("2727", "۱۴۰۵/۰۹/۲۸", "پیام اول"),
                                Triple("2726", "۱۴۰۵/۰۹/۲۸", "پیام دوم")
                            ),
                            "\"v1\"", null
                        )
                    } else if (url.contains("cid=2727")) {
                        NetworkFetchResult.Success(
                            url,
                            detailHtml("۱۴۰۵/۰۹/۲۸", "پیام اول", "متن کامل پیام اول با موفقیت ذخیره شد."),
                            null, null
                        )
                    } else if (failDetail2726) {
                        NetworkFetchResult.Error("قطع موقت", "IO", isTransient = true)
                    } else {
                        NetworkFetchResult.Success(
                            url,
                            detailHtml("۱۴۰۵/۰۹/۲۸", "پیام دوم", "متن کامل پیام دوم."),
                            null, null
                        )
                    }
                }
            }
        }

        val coordinator = SyncCoordinator(
            repository = repository,
            networkClient = fakeNet,
            isNetworkAvailable = { online },
            scheduleBackgroundContinuation = {},
            startDelayMs = 0L,
            maxConcurrentDetails = 1
        )

        // First run: 2727 succeeds, 2726 fails transiently
        coordinator.runSync()
        val m1 = repository.getMessageBySourceKey("rahbar.ir:2727")!!
        val m2 = repository.getMessageBySourceKey("rahbar.ir:2726")!!
        assertEquals(ContentStatus.SAVED.name, m1.contentStatus)
        assertEquals(ContentStatus.FAILED.name, m2.contentStatus)

        // Invalid 200 HTML -> MUST NOT wipe data or show UP_TO_DATE!
        mode = "INVALID_200"
        coordinator.runSync()
        assertEquals(SyncPhase.INVALID_STRUCTURE, coordinator.state.value.phase)
        assertEquals(2, repository.getAllMessages().size)

        // 429 rate limit -> stops gracefully
        mode = "RATE_LIMIT"
        coordinator.runSync()
        assertEquals(SyncPhase.RATE_LIMITED, coordinator.state.value.phase)

        // 304 on archive list -> MUST STILL drain pending queue after retryFailed!
        mode = "LIST_304"
        failDetail2726 = false
        coordinator.runSync(retryFailed = true)
        assertEquals(ContentStatus.SAVED.name, repository.getMessageBySourceKey("rahbar.ir:2726")!!.contentStatus)
        assertEquals(SyncPhase.UP_TO_DATE, coordinator.state.value.phase)
    }

    // Criterion 6 & 7: Revision re-anchoring, remove-color keeps note, JSON backup/restore conflict handling & Markdown
    @Test
    fun `criterion 6 and 7 - annotations survive revision update and json backup handles duplicates and conflicts`() = runTest {
        val fakeNet = FakeNetworkClient { url, _, _ ->
            if (url == "https://rahbar.ir/messages") {
                NetworkFetchResult.Success(
                    url,
                    archiveHtml(Triple("2727", "۱۴۰۵/۰۹/۲۸", "پیام نمونه")),
                    null, null
                )
            } else {
                NetworkFetchResult.Success(
                    url,
                    detailHtml("۱۴۰۵/۰۹/۲۸", "پیام نمونه", "پاراگراف نخست دربارهٔ امید و هم\u200cافزایی علمی در کشور است."),
                    null, null
                )
            }
        }
        val coordinator = SyncCoordinator(
            repository = repository,
            networkClient = fakeNet,
            isNetworkAvailable = { true },
            scheduleBackgroundContinuation = {},
            startDelayMs = 0L
        )
        coordinator.runSync()

        val msg = repository.getMessageBySourceKey("rahbar.ir:2727")!!
        val rev1 = repository.getCurrentRevision(msg.id)!!
        val quote = "امید و هم\u200cافزایی علمی"
        val start = rev1.bodyText.indexOf(quote)
        val end = start + quote.length
        assertTrue(start >= 0)

        val annId = repository.createAnnotation(
            messageId = msg.id,
            sectionType = AnnotationSection.BODY,
            kind = AnnotationKind.HIGHLIGHT,
            color = HighlightColor.MINT,
            startOffset = start,
            endOffset = end,
            selectedQuote = quote,
            sourceSectionText = rev1.bodyText,
            noteText = "نکتهٔ مهم پژوهشی",
            tagsCsv = "علمی,امید",
            isPinned = true
        )
        repository.setBookmarked(msg.id, true)

        // Removing color MUST keep attached note!
        repository.removeHighlightColor(annId)
        val afterRemoveColor = repository.getAllActiveAnnotations().first { it.id == annId }
        assertEquals(HighlightColor.NONE.key, afterRemoveColor.colorKey)
        assertEquals("نکتهٔ مهم پژوهشی", afterRemoveColor.noteText)

        // Update message with prepended paragraph -> annotation relocates safely!
        val updatedText = "بند جدید آغازین.\n\n${rev1.bodyText}"
        repository.saveFetchedDetail(
            messageId = msg.id,
            detail = com.example.data.network.ParsedMessageDetail(
                preTitle = null,
                title = "پیام نمونه",
                lead = null,
                bodyText = updatedText,
                jalaliDate = null,
                rawDateText = null
            ),
            etag = null,
            lastModified = null
        )
        val relocated = repository.getAllActiveAnnotations().first { it.id == annId }
        assertEquals(AnchorStatus.RELOCATED.name, relocated.anchorStatus)
        assertEquals(quote, updatedText.substring(relocated.startOffset, relocated.endOffset))

        // Export JSON + Markdown
        val jsonBackup = backupManager.exportJson()
        val mdExport = backupManager.exportMarkdown()
        assertTrue(mdExport.contains("نکتهٔ مهم پژوهشی"))
        assertTrue(mdExport.contains("https://rahbar.ir/speech?cid=2727"))

        // Duplicate import -> skippedDuplicates = 1, imported = 0
        val dupReport = backupManager.importJson(jsonBackup)
        assertEquals(0, dupReport.importedAnnotations)
        assertEquals(1, dupReport.skippedDuplicates)
        assertEquals(0, dupReport.conflictsPreserved)

        // Conflict import -> existing note mutated in backup -> preserves original + saves conflict copy
        val conflictingJson = jsonBackup.replace("نکتهٔ مهم پژوهشی", "یادداشت تغییریافته")
        val conflictReport = backupManager.importJson(conflictingJson)
        assertEquals(1, conflictReport.conflictsPreserved)
        assertEquals(2, repository.getAllActiveAnnotations().size)
        val originals = repository.getAllActiveAnnotations()
        assertTrue(originals.any { it.noteText == "نکتهٔ مهم پژوهشی" })
        assertTrue(originals.any { it.noteText?.contains("یادداشت تغییریافته") == true && it.anchorStatus == AnchorStatus.NEEDS_REVIEW.name })
    }

    @Test
    fun `custom title editing persists across search and saved ai archive supports save and delete`() = runTest {
        val fakeNet = FakeNetworkClient { url, _, _ ->
            if (url == "https://rahbar.ir/messages") {
                NetworkFetchResult.Success(
                    url,
                    archiveHtml(Triple("3100", "۱۴۰۵/۱۰/۰۱", "عنوان اشتباه اولیه")),
                    null, null
                )
            } else {
                NetworkFetchResult.Success(
                    url,
                    detailHtml("۱۴۰۵/۱۰/۰۱", "عنوان اشتباه اولیه", "متن پیام دربارهٔ اتحاد و پیشرفت علمی ملت ایران."),
                    null, null
                )
            }
        }
        val coordinator = SyncCoordinator(
            repository = repository,
            networkClient = fakeNet,
            isNetworkAvailable = { true },
            scheduleBackgroundContinuation = {},
            startDelayMs = 0L
        )
        coordinator.runSync()

        val msg = repository.getMessageBySourceKey("rahbar.ir:3100")!!
        assertEquals("عنوان اشتباه اولیه", msg.displayTitle)

        repository.setCustomTitle(msg.id, "عنوان اصلاح‌شدهٔ پیام")
        val updated = repository.getMessageBySourceKey("rahbar.ir:3100")!!
        assertEquals("عنوان اصلاح‌شدهٔ پیام", updated.displayTitle)
        assertEquals("عنوان اشتباه اولیه", updated.title)

        // Search finds the custom title AND body match offset
        val titleHits = repository.searchOffline("اصلاح‌شده")
        assertTrue(titleHits.any { it.message.id == msg.id })
        val bodyHits = repository.searchOffline("اتحاد و پیشرفت")
        val hit = bodyHits.firstOrNull { it.message.id == msg.id }
        assertNotNull(hit)
        assertNotNull(hit!!.matchOffsetInBody)

        // Clearing customTitle restores original title
        repository.setCustomTitle(msg.id, null)
        assertEquals("عنوان اشتباه اولیه", repository.getMessageBySourceKey("rahbar.ir:3100")!!.displayTitle)

        // Saved AI Q&A archive CRUD
        val savedId = repository.saveAiQa(
            SavedAiQaEntity(
                question = "پیام‌های سال ۱۴۰۵ دربارهٔ علم چه می‌گویند؟",
                answerText = "بر اساس آرشیو، بر پیشرفت علمی تأکید شده است.",
                modelLabel = "Gemini 3.5 Flash Lite",
                sourcesJson = "[]",
                createdAt = System.currentTimeMillis()
            )
        )
        val afterInsert = repository.observeSavedAiQa().first()
        assertEquals(1, afterInsert.size)
        assertEquals("پیام‌های سال ۱۴۰۵ دربارهٔ علم چه می‌گویند؟", afterInsert.first().question)

        repository.deleteSavedAiQa(savedId)
        assertTrue(repository.observeSavedAiQa().first().isEmpty())
    }

    @Test
    fun `scrolling to bottom never auto marks message as read`() = runTest {
        val fakeNet = FakeNetworkClient { url, _, _ ->
            if (url == "https://rahbar.ir/messages") {
                NetworkFetchResult.Success(
                    url,
                    archiveHtml(Triple("4200", "۱۴۰۵/۱۰/۰۲", "پیام آزمون مطالعهٔ دستی")),
                    null, null
                )
            } else {
                NetworkFetchResult.Success(
                    url,
                    detailHtml("۱۴۰۵/۱۰/۰۲", "پیام آزمون مطالعهٔ دستی", "این متن طولانی برای بررسی عدم تیک خوردن خودکار پیام هنگام رسیدن به انتهای متن است."),
                    null, null
                )
            }
        }
        val coordinator = SyncCoordinator(
            repository = repository,
            networkClient = fakeNet,
            isNetworkAvailable = { true },
            scheduleBackgroundContinuation = {},
            startDelayMs = 0L
        )
        coordinator.runSync()

        val msg = repository.getMessageBySourceKey("rahbar.ir:4200")!!
        assertEquals(false, msg.isRead)

        // Simulate scrolling all the way to the bottom (100%)
        repository.updateReadingPosition(msg.id, paragraphIndex = 10, charOffset = 120, progressFraction = 1.0f)
        val afterScroll = repository.getMessageBySourceKey("rahbar.ir:4200")!!
        assertEquals(false, afterScroll.isRead)
        assertEquals(1.0f, afterScroll.readingProgressFraction, 0.001f)

        // Manual toggle DOES mark it read
        repository.setRead(msg.id, true)
        assertEquals(true, repository.getMessageBySourceKey("rahbar.ir:4200")!!.isRead)
    }

    @Test
    fun `cloud restore preserves read bookmark customTitle progress and ai archive even with newer local updatedAt`() = runTest {
        val fakeNet = FakeNetworkClient { url, _, _ ->
            if (url == "https://rahbar.ir/messages") {
                NetworkFetchResult.Success(
                    url,
                    archiveHtml(Triple("5100", "۱۴۰۵/۱۰/۰۵", "پیام آزمایشی بکاپ")),
                    null, null
                )
            } else {
                NetworkFetchResult.Success(
                    url,
                    detailHtml("۱۴۰۵/۱۰/۰۵", "پیام آزمایشی بکاپ", "متن کامل پیام آزمایشی برای تست بازیابی کامل ابری."),
                    null, null
                )
            }
        }
        val coordinator = SyncCoordinator(
            repository = repository,
            networkClient = fakeNet,
            isNetworkAvailable = { true },
            scheduleBackgroundContinuation = {},
            startDelayMs = 0L
        )
        coordinator.runSync()

        // Local device just synced from web so msg.updatedAt is NOW (much newer than cloud timestamp!)
        val localMsg = repository.getMessageBySourceKey("rahbar.ir:5100")!!
        val olderCloudTs = (localMsg.updatedAt - 10_000_000L).coerceAtLeast(1_000L)

        // Pre-insert an AI QA item that will be marked deleted in cloud
        val deletedQaCreatedAt = 1_700_000_000_000L
        val deletedQaQuestion = "سوال حذف‌شده در فضای ابری"
        repository.saveAiQa(
            SavedAiQaEntity(
                question = deletedQaQuestion,
                answerText = "پاسخ قدیمی",
                modelLabel = "Fast",
                sourcesJson = "[]",
                createdAt = deletedQaCreatedAt
            )
        )

        val keptQaCreatedAt = 1_700_000_100_000L
        val keptQaQuestion = "سوال ذخیره‌شده در جیمیل"

        val summary = repository.applyCloudRestore(
            cloudAnnotations = emptyList(),
            cloudStates = listOf(
                CloudMessageStateRecord(
                    stateId = "state_5100",
                    sourceKey = "rahbar.ir:5100",
                    canonicalUrl = localMsg.canonicalUrl,
                    title = localMsg.title,
                    customTitle = "عنوان اختصاصی کاربر",
                    dateFormatted = localMsg.dateFormatted,
                    read = true,
                    bookmarked = true,
                    readingParagraphIndex = 3,
                    readingCharOffset = 45,
                    readingProgressFraction = 0.72f,
                    clientUpdatedAtMs = olderCloudTs
                )
            ),
            cloudAiArchive = listOf(
                CloudAiArchiveRecord(
                    qaId = ArchiveRepository.aiArchiveDocId(deletedQaQuestion, deletedQaCreatedAt),
                    question = deletedQaQuestion,
                    answerText = "پاسخ قدیمی",
                    modelLabel = "Fast",
                    sourcesJson = "[]",
                    deleted = true,
                    itemCreatedAtMs = deletedQaCreatedAt,
                    clientUpdatedAtMs = System.currentTimeMillis()
                ),
                CloudAiArchiveRecord(
                    qaId = ArchiveRepository.aiArchiveDocId(keptQaQuestion, keptQaCreatedAt),
                    question = keptQaQuestion,
                    answerText = "پاسخ بازیابی‌شده از جیمیل",
                    modelLabel = "Gemini 3.5 Flash Lite",
                    sourcesJson = "[]",
                    deleted = false,
                    itemCreatedAtMs = keptQaCreatedAt,
                    clientUpdatedAtMs = System.currentTimeMillis()
                )
            ),
            forceApply = false
        )

        val restoredMsg = repository.getMessageBySourceKey("rahbar.ir:5100")!!
        assertEquals(true, restoredMsg.isRead)
        assertEquals(true, restoredMsg.isBookmarked)
        assertEquals("عنوان اختصاصی کاربر", restoredMsg.customTitle)
        assertEquals(3, restoredMsg.readingParagraphIndex)
        assertEquals(45, restoredMsg.readingCharOffset)
        assertEquals(0.72f, restoredMsg.readingProgressFraction, 0.001f)
        assertEquals(1, summary.restoredMessageStates)

        // Apply same AI archive restore twice to verify idempotency (no duplicates!)
        repository.applyCloudRestore(
            cloudAnnotations = emptyList(),
            cloudStates = emptyList(),
            cloudAiArchive = listOf(
                CloudAiArchiveRecord(
                    qaId = ArchiveRepository.aiArchiveDocId(keptQaQuestion, keptQaCreatedAt),
                    question = keptQaQuestion,
                    answerText = "پاسخ بازیابی‌شده از جیمیل",
                    modelLabel = "Gemini 3.5 Flash Lite",
                    sourcesJson = "[]",
                    deleted = false,
                    itemCreatedAtMs = keptQaCreatedAt,
                    clientUpdatedAtMs = System.currentTimeMillis()
                )
            ),
            forceApply = false
        )
        val finalArchive = repository.getAllSavedAiQa()
        assertEquals(1, finalArchive.size)
        assertEquals(keptQaQuestion, finalArchive.first().question)
    }
}
