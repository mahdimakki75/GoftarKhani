package com.example

import com.example.core.AnnotationAnchorEngine
import com.example.core.EdgeGecTokenV2
import com.example.core.EdgeVoiceOption
import com.example.core.JalaliCalendar
import com.example.core.PersianDigits
import com.example.core.PersianSeason
import com.example.core.PersianTextNormalizer
import com.example.core.SafeUrlValidator
import com.example.core.TtsEngineMode
import com.example.core.TtsTonePreset
import com.example.core.buildEdgeSsml
import com.example.core.escapeXmlForSsml
import com.example.core.floatSamplesToPcm16
import com.example.core.formatTtsError
import com.example.core.isSafeArchiveEntryPath
import com.example.core.parseEdgeAudioBinaryFrame
import com.example.core.parsePcmSampleRate
import com.example.core.scorePersianVoicePreference
import com.example.core.splitTextIntoTtsChunks
import com.example.data.ai.AiAccuracyLevel
import com.example.data.ai.AiModelOption
import com.example.data.ai.parseThreeCategoryAiAnswer
import com.example.data.ai.verifyAiPin
import java.io.File
import com.example.data.cloud.formatGoogleAuthError
import com.example.data.db.AnchorStatus
import com.example.data.network.ArchiveParseResult
import com.example.data.network.DetailParseResult
import com.example.data.network.RahbarHtmlParser
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.ReaderSettings
import com.example.data.sync.SyncCoordinator
import com.example.ui.screens.expandRangeToParagraph
import com.example.ui.screens.expandRangeToSentence
import com.example.ui.theme.GoftarkhaniTypography
import com.example.ui.theme.scaledGoftarkhaniTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicAndParserTest {

    // Criterion 1: cid=2727 (with preTitle+lead+body) & cid=2726 (no preTitle, no lead, NEVER fabricated!)
    @Test
    fun `criterion 1 - parses cid 2727 and 2726 independently without fabricating lead`() {
        val listHtml = """
            <html><body>
              <div class="archive-news-item">
                <a href="/speech?cid=2727">
                  <div class="archive-news-item-pre-title">در پی درگذشت عالم مجاهد</div>
                  <div class="archive-news-item-title">پیام تسلیت به مناسبت رحلت آیت‌الله</div>
                  <div class="archive-news-item-create-date">۱۴۰۵/۰۹/۲۸</div>
                </a>
              </div>
              <div class="archive-news-item">
                <a href="/speech?cid=2726">
                  <div class="archive-news-item-title">پیام تبریک روز پرستار</div>
                  <div class="archive-news-item-create-date">۱۴۰۵/۰۹/۲۸</div>
                </a>
              </div>
              <!-- Should be ignored -->
              <a href="/en/speech?cid=999">English</a>
              <a href="/news/123">News</a>
              <a href="/keywords/test">Tag</a>
            </body></html>
        """.trimIndent()

        val listResult = RahbarHtmlParser.parseArchivePage(listHtml, "https://rahbar.ir/messages")
        assertTrue(listResult is ArchiveParseResult.Success)
        val items = (listResult as ArchiveParseResult.Success).items
        assertEquals(2, items.size)
        assertEquals("rahbar.ir:2727", items[0].sourceKey)
        assertEquals("rahbar.ir:2726", items[1].sourceKey)
        assertEquals(items[0].jalaliDate, items[1].jalaliDate)
        assertEquals("پاییز ۱۴۰۵", items[0].jalaliDate!!.folderTitle())
        assertEquals("در پی درگذشت عالم مجاهد", items[0].preTitle)
        assertNull(items[1].preTitle)

        val detail2727 = """
            <html><body>
              <div class="content-printable">
                <div class="nopic-top-pretitle">در پی درگذشت عالم مجاهد</div>
                <h1 class="nopic-top-title">پیام تسلیت به مناسبت رحلت آیت‌الله</h1>
                <div class="nopic-content-date">۱۴۰۵/۰۹/۲۸</div>
                <div class="content-view-lead">متن پیام تسلیت به شرح زیر است.</div>
                <div class="content-view-text">
                  <p>بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ</p>
                  <p>خبر درگذشت آن عالم بزرگوار موجب تأثر این‌جانب گردید.</p>
                  <script>alert('ignore me')</script>
                  <button class="print-btn">چاپ</button>
                  <p>والسّلام علیکم و رحمة‌الله</p>
                </div>
              </div>
            </body></html>
        """.trimIndent()

        val parsed2727 = RahbarHtmlParser.parseDetailPage(detail2727, "https://rahbar.ir/speech?cid=2727")
        assertTrue(parsed2727 is DetailParseResult.Success)
        val d1 = (parsed2727 as DetailParseResult.Success).detail
        assertEquals("در پی درگذشت عالم مجاهد", d1.preTitle)
        assertEquals("متن پیام تسلیت به شرح زیر است.", d1.lead)
        assertTrue(d1.bodyText.contains("این‌جانب")) // ZWNJ preserved!
        assertTrue(d1.bodyText.contains("بِسْمِ اللَّهِ")) // diacritics preserved!
        assertFalse(d1.bodyText.contains("alert"))
        assertFalse(d1.bodyText.contains("چاپ"))

        val detail2726 = """
            <html><body>
              <div class="text-view-page">
                <h1 class="nopic-top-title">پیام تبریک روز پرستار</h1>
                <div class="nopic-content-date">۱۴۰۵/۰۹/۲۸</div>
                <div class="content-view-text">
                  <p>این روز مبارک را به همهٔ پرستاران عزیز تبریک می‌گویم و از زحمات شبانه‌روزی شما سپاسگزارم.</p>
                </div>
              </div>
            </body></html>
        """.trimIndent()

        val parsed2726 = RahbarHtmlParser.parseDetailPage(detail2726, "https://rahbar.ir/speech?cid=2726")
        assertTrue(parsed2726 is DetailParseResult.Success)
        val d2 = (parsed2726 as DetailParseResult.Success).detail
        assertNull(d2.preTitle)
        assertNull(d2.lead) // NEVER fabricated from first sentence!
        assertTrue(d2.bodyText.contains("شبانه‌روزی"))
    }

    // Criterion 2: Jalali boundaries, leap years, all 3 digit scripts, Nowruz 1404/12/29 in Winter 1404
    @Test
    fun `criterion 2 - jalali boundaries leap years and digit scripts`() {
        val nowruz1404 = JalaliCalendar.parse("۱۴۰۴/۱۲/۲۹")
        assertNotNull(nowruz1404)
        assertEquals(1404, nowruz1404!!.year)
        assertEquals(PersianSeason.WINTER, nowruz1404.season)
        assertEquals("زمستان ۱۴۰۴", nowruz1404.folderTitle())
        assertEquals("۱۴۰۴/۱۲/۲۹", nowruz1404.formatPersian())
        assertEquals(14041229, nowruz1404.sortKey)

        // Month boundaries across Latin, Persian, Arabic digits
        assertEquals(PersianSeason.SPRING, JalaliCalendar.parse("1405/3/31")!!.season)
        assertEquals(PersianSeason.SUMMER, JalaliCalendar.parse("۱۴۰۵/۴/۱")!!.season)
        assertEquals(PersianSeason.SUMMER, JalaliCalendar.parse("١٤٠٥/٠٦/٣١")!!.season)
        assertEquals(PersianSeason.AUTUMN, JalaliCalendar.parse("1405/7/1")!!.season)
        assertEquals(PersianSeason.AUTUMN, JalaliCalendar.parse("۱۴۰۵/۰۹/۳۰")!!.season)
        assertEquals(PersianSeason.WINTER, JalaliCalendar.parse("١٤٠٥/١٠/١")!!.season)
        assertEquals(PersianSeason.SPRING, JalaliCalendar.parse("1405/01/01")!!.season)

        // Leap years
        assertTrue(JalaliCalendar.isLeapYear(1403))
        assertNotNull(JalaliCalendar.parse("1403/12/30"))
        assertFalse(JalaliCalendar.isLeapYear(1404))
        assertNull(JalaliCalendar.parse("1404/12/30"))
        assertNotNull(JalaliCalendar.parse("1404/12/29"))

        // Textual date
        assertEquals(14050928, JalaliCalendar.parse("۲۸ آذر ۱۴۰۵")!!.sortKey)
    }

    // Criterion 3: 66 unique links split into 23 Autumn 1405, 20 Summer 1405, 17 Spring 1405, 6 Winter 1404
    @Test
    fun `criterion 3 - archive 66 items season distribution matches exactly`() {
        val rows = StringBuilder()
        var cid = 2700
        fun addBatch(count: Int, date: String, titlePrefix: String) {
            repeat(count) { i ->
                cid++
                rows.append(
                    """
                    <div class="archive-news-item">
                      <a href="/speech?cid=$cid">
                        <div class="archive-news-item-title">$titlePrefix ${i + 1}</div>
                        <div class="archive-news-item-create-date">$date</div>
                      </a>
                    </div>
                    """.trimIndent()
                )
            }
        }
        addBatch(23, "۱۴۰۵/۰۹/۱۰", "پیام پاییز")
        addBatch(20, "۱۴۰۵/۰۵/۱۵", "پیام تابستان")
        addBatch(17, "۱۴۰۵/۰۲/۲۰", "پیام بهار")
        addBatch(6, "۱۴۰۴/۱۲/۲۹", "پیام زمستان ۱۴۰۵") // Title has 1405, date is 1404!

        val html = "<html><body>$rows</body></html>"
        val res = RahbarHtmlParser.parseArchivePage(html) as ArchiveParseResult.Success
        assertEquals(66, res.items.size)
        val grouped = res.items.groupBy { it.jalaliDate!!.folderTitle() }
        assertEquals(23, grouped["پاییز ۱۴۰۵"]?.size)
        assertEquals(20, grouped["تابستان ۱۴۰۵"]?.size)
        assertEquals(17, grouped["بهار ۱۴۰۵"]?.size)
        assertEquals(6, grouped["زمستان ۱۴۰۴"]?.size)
        assertEquals(66, grouped.values.sumOf { it.size })
    }

    @Test
    fun `url validator enforces strict https rahbar host and cid identity`() {
        assertTrue(SafeUrlValidator.isAllowedHttpsUrl("https://rahbar.ir/messages"))
        assertTrue(SafeUrlValidator.isAllowedHttpsUrl("https://www.rahbar.ir/speech?cid=2727"))
        assertFalse(SafeUrlValidator.isAllowedHttpsUrl("http://rahbar.ir/messages"))
        assertFalse(SafeUrlValidator.isAllowedHttpsUrl("https://evilrahbar.ir/messages"))
        assertFalse(SafeUrlValidator.isAllowedHttpsUrl("https://rahbar.ir.evil.com/messages"))
        assertFalse(SafeUrlValidator.isAllowedHttpsUrl("https://user@rahbar.ir/messages"))
        assertFalse(SafeUrlValidator.isAllowedHttpsUrl("https://1.2.3.4/messages"))

        val id = SafeUrlValidator.extractMessageIdentity("https://rahbar.ir/messages", "/speech?cid=2727")
        assertNotNull(id)
        assertEquals("rahbar.ir:2727", id!!.sourceKey)
        assertEquals("https://rahbar.ir/speech?cid=2727", id.canonicalUrl)
    }

    @Test
    fun `incomplete body and invalid html structure are rejected cleanly`() {
        val leadOnly = """
            <div class="content-printable">
              <h1 class="nopic-top-title">عنوان پیام</h1>
              <div class="content-view-lead">این فقط مقدمه است.</div>
            </div>
        """.trimIndent()
        assertTrue(RahbarHtmlParser.parseDetailPage(leadOnly, "https://rahbar.ir/speech?cid=1") is DetailParseResult.IncompleteBody)

        val changedTemplate = "<html><body><div class='maintenance'>در حال به‌روزرسانی</div></body></html>"
        assertTrue(RahbarHtmlParser.parseArchivePage(changedTemplate) is ArchiveParseResult.InvalidStructure)
        assertTrue(RahbarHtmlParser.parseDetailPage(changedTemplate, "https://rahbar.ir/speech?cid=1") is DetailParseResult.InvalidStructure)
    }

    // Criterion 6: ZWNJ anchor relocation vs ambiguous duplicate protection
    @Test
    fun `criterion 6 - annotation anchor relocates safely and flags ambiguous duplicates`() {
        val quote = "این‌جانب توصیه می‌کنم"
        val original = "مقدمهٔ نخست.\n\nملت عزیز! $quote که همواره هوشیار باشید.\n\nپایان پیام."
        val start = original.indexOf(quote)
        val end = start + quote.length
        val ctx = AnnotationAnchorEngine.extractContext(original, start, end)

        // Exact match
        val exact = AnnotationAnchorEngine.relocate(original, start, end, quote, ctx.prefixContext, ctx.suffixContext)
        assertEquals(AnchorStatus.EXACT, exact.status)
        assertEquals(start, exact.startOffset)

        // Prepend paragraph -> unique relocation
        val prepended = "بند جدید در ابتدای متن.\n\n$original"
        val relocated = AnnotationAnchorEngine.relocate(prepended, start, end, quote, ctx.prefixContext, ctx.suffixContext)
        assertEquals(AnchorStatus.RELOCATED, relocated.status)
        assertEquals(quote, prepended.substring(relocated.startOffset, relocated.endOffset))

        // Duplicate identical context -> AMBIGUOUS -> MUST return NEEDS_REVIEW!
        val ambiguous = "ملت عزیز! $quote که همواره هوشیار باشید.\n\nملت عزیز! $quote که همواره هوشیار باشید."
        val ambRes = AnnotationAnchorEngine.relocate(ambiguous, start, end, quote, ctx.prefixContext, ctx.suffixContext)
        assertEquals(AnchorStatus.NEEDS_REVIEW, ambRes.status)

        // Duplicate with distinct context -> confidently relocates to the right match!
        val distinct = "بخش دیگر: $quote در امور علمی.\n\nملت عزیز! $quote که همواره هوشیار باشید."
        val distRes = AnnotationAnchorEngine.relocate(distinct, start, end, quote, ctx.prefixContext, ctx.suffixContext)
        assertEquals(AnchorStatus.RELOCATED, distRes.status)
        assertTrue(distRes.startOffset > distinct.indexOf("ملت عزیز!"))
    }

    @Test
    fun `persian normalizer folds search variants without modifying original snippet`() {
        val orig = "پيشرفت كشاورزي و همكاري در سال ۱۴۰۵ به\u200cصورت پايدار ادامه دارد."
        val norm = PersianTextNormalizer.normalizeForSearch(orig)
        assertTrue(norm.contains("پیشرفت"))
        assertTrue(norm.contains("کشاورزی"))
        assertTrue(norm.contains("1405"))
        assertTrue(norm.contains("به صورت"))

        val snippet = PersianTextNormalizer.extractSnippet(orig, "به‌صورت پایدار")
        assertNotNull(snippet)
        assertTrue(snippet!!.contains("به\u200cصورت")) // original untouched ZWNJ!
    }

    @Test
    fun `detail parser falls back to archive title when heading missing`() {
        val htmlWithoutH1 = """
            <html><body>
              <div class="content-printable">
                <div class="nopic-content-date">۱۴۰۵/۱۰/۰۱</div>
                <div class="content-view-text">
                  <p>این متن کامل پیام است که بدون تگ عنوان اصلی در صفحهٔ جزئیات قرار گرفته است.</p>
                </div>
              </div>
            </body></html>
        """.trimIndent()

        val result = RahbarHtmlParser.parseDetailPage(
            html = htmlWithoutH1,
            pageUrl = "https://rahbar.ir/speech?cid=3001",
            fallbackTitle = "پیام مندرج در فهرست آرشیو"
        )
        assertTrue(result is DetailParseResult.Success)
        val detail = (result as DetailParseResult.Success).detail
        assertEquals("پیام مندرج در فهرست آرشیو", detail.title)
        assertTrue(detail.bodyText.contains("متن کامل پیام"))
    }

    @Test
    fun `ai model option coerces unsupported minimal thinking level safely`() {
        assertEquals(AiAccuracyLevel.LOW, AiModelOption.HYDROGEN.coerceLevel(AiAccuracyLevel.MINIMAL))
        assertEquals(AiAccuracyLevel.LOW, AiModelOption.FLASH_38.coerceLevel(AiAccuracyLevel.MINIMAL))
        assertEquals(AiAccuracyLevel.MINIMAL, AiModelOption.FLASH_LITE.coerceLevel(AiAccuracyLevel.MINIMAL))

        assertEquals(AiAccuracyLevel.HIGH, AiModelOption.HYDROGEN.coerceLevel(AiAccuracyLevel.HIGH))
        assertEquals(AiAccuracyLevel.MEDIUM, AiModelOption.FLASH_38.coerceLevel(AiAccuracyLevel.MEDIUM))
        assertEquals(AiAccuracyLevel.LOW, AiModelOption.FLASH_LITE.coerceLevel(AiAccuracyLevel.LOW))
    }

    @Test
    fun `findFirstMatchRange maps normalized query back to exact original span`() {
        val text = "در پايان، هم\u200cكاري علمی در سال ۱۴۰۵ ادامه می\u200cیابد."
        val range = PersianTextNormalizer.findFirstMatchRange(text, "همکاری علمی")
        assertNotNull(range)
        val matched = text.substring(range!!.first, range.last + 1)
        assertTrue(matched.contains("هم\u200cكاري"))
        assertTrue(matched.contains("علمی"))
        assertEquals(range.first, PersianTextNormalizer.findFirstMatchOffset(text, "همکاری علمی"))

        val digitRange = PersianTextNormalizer.findFirstMatchRange(text, "1405")
        assertNotNull(digitRange)
        assertEquals("۱۴۰۵", text.substring(digitRange!!.first, digitRange.last + 1))
        assertNull(PersianTextNormalizer.findFirstMatchRange(text, "عبارت ناموجود"))
    }

    @Test
    fun `default ai model is lightest flash lite with minimal accuracy and pin accepts all scripts`() {
        assertEquals(AiModelOption.FLASH_LITE, AiModelOption.fromId(null))
        assertEquals(AiAccuracyLevel.MINIMAL, AiAccuracyLevel.fromKey(null))
        assertEquals(AiAccuracyLevel.MINIMAL, AiModelOption.FLASH_LITE.defaultLevel)

        assertEquals("8888", PersianDigits.toLatin("۸۸۸۸").trim())
        assertEquals("8888", PersianDigits.toLatin("٨٨٨٨").trim())
        assertEquals("8888", PersianDigits.toLatin(" 8888 ").trim())
    }

    @Test
    fun `sentence and paragraph expanders snap cleanly and ui typography scales independently`() {
        val body = "جملهٔ اول اینجاست. جملهٔ دوم دربارهٔ علم و ایمان است؟ جملهٔ سوم.\nبند دوم آغاز شد."
        val start = body.indexOf("علم")
        val end = start + 3

        val (sStart, sEnd) = expandRangeToSentence(body, start, end)
        assertEquals("جملهٔ دوم دربارهٔ علم و ایمان است؟", body.substring(sStart, sEnd))

        val (pStart, pEnd) = expandRangeToParagraph(body, start, end)
        assertEquals("جملهٔ اول اینجاست. جملهٔ دوم دربارهٔ علم و ایمان است؟ جملهٔ سوم.", body.substring(pStart, pEnd))

        val scaled = scaledGoftarkhaniTypography(1.25f)
        assertEquals(GoftarkhaniTypography.bodyMedium.fontSize.value * 1.25f, scaled.bodyMedium.fontSize.value, 0.01f)
        assertEquals(14f, GoftarkhaniTypography.bodyMedium.fontSize.value, 0.01f)
    }

    @Test
    fun `tts chunk splitter preserves exact offsets and enforces max chunk size`() {
        val sample = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ.\n\n" +
            "در این پیام دربارهٔ وحدت ملی و پیشرفت علمی سخن گفته می‌شود. " +
            "***\n" +
            "«" + "تلاش مجاهدانه و امید به آیندهٔ روشن همواره رمز پیروزی ملت ایران بوده است ".repeat(8) + "»."
        val chunks = splitTextIntoTtsChunks(sample, maxChunkChars = 220)
        assertTrue(chunks.size >= 4)
        chunks.forEachIndexed { idx, chunk ->
            assertEquals(idx, chunk.index)
            assertEquals(chunk.text, sample.substring(chunk.startOffset, chunk.endOffset))
            assertTrue(chunk.text.any { it.isLetterOrDigit() })
            assertTrue("Chunk too long: ${chunk.text.length}", chunk.text.length <= 240)
        }
        assertFalse(chunks.any { it.text.trim() == "***" })
    }

    @Test
    fun `tts voice scoring prefers offline male persian voices over neutral female and online`() {
        val offlineMale = scorePersianVoicePreference("fa-ir-x-fam-local", isOffline = true)
        val offlineNeutral = scorePersianVoicePreference("fa-ir-x-fad-network", isOffline = true)
        val offlineFemale = scorePersianVoicePreference("fa-ir-x-faf-local", isOffline = true)
        val onlineMale = scorePersianVoicePreference("fa-ir-x-male-network", isOffline = false)

        assertTrue(offlineMale >= offlineNeutral)
        assertTrue(offlineNeutral > offlineFemale)
        assertTrue(offlineFemale > onlineMale)
        assertEquals(TtsTonePreset.MALE_DEEP, TtsTonePreset.fromKey(null))
        assertEquals(TtsTonePreset.MALE_DEEP, TtsTonePreset.fromKey("UNKNOWN"))
        assertEquals(TtsTonePreset.NATURAL, TtsTonePreset.fromKey("NATURAL"))
    }

    @Test
    fun `default theme is light day mode and error formatters hide raw html`() {
        assertEquals(AppThemeMode.LIGHT, ReaderSettings().themeMode)

        val html403 = IllegalStateException(
            "An internal error has occurred. [ Json conversion failed! Failed to parse error for string [<!DOCTYPE html><title>Error 403 (Forbidden)</title>/identitytoolkit/v3/relyingparty/verifyAssertion] ]"
        )
        val authMsg = formatGoogleAuthError(html403)
        assertFalse(authMsg.contains("<!DOCTYPE", ignoreCase = true))
        assertFalse(authMsg.contains("verifyAssertion", ignoreCase = true))
        assertTrue(authMsg.contains("فیلترشکن"))

        val ttsMsg = formatTtsError(html403)
        assertFalse(ttsMsg.contains("<!DOCTYPE", ignoreCase = true))
        assertTrue(ttsMsg.contains("فیلترشکن"))

        val appCheckMsg = formatTtsError(IllegalStateException("App Check token is invalid"))
        assertTrue(appCheckMsg.contains("App Check"))

        assertEquals(24000, parsePcmSampleRate("audio/L16;codec=pcm;rate=24000"))
        assertEquals(16000, parsePcmSampleRate("audio/pcm;rate=16000"))
        assertEquals(24000, parsePcmSampleRate("audio/L16"))
    }

    @Test
    fun `three category ai parser extracts all three leader sections cleanly`() {
        val raw = """
            ### ۱. بر اساس بیانات امام سید مجتبی خامنه ای
            در پیام‌های ذخیره‌شده بر وحدت تأکید شده است.

            ### ۲. بر اساس بیانات امام شهید
            رهبر شهید بارها بر همدلی و هوشیاری ملت تأکید داشتند.

            ### ۳. بر اساس بیانات امام خمینی
            امام خمینی وحدت کلمه را رمز پیروزی می‌دانستند.
        """.trimIndent()

        val parsed = parseThreeCategoryAiAnswer(raw)
        assertNotNull(parsed)
        assertTrue(parsed!!.mojtabaSection.contains("وحدت تأکید"))
        assertTrue(parsed.shahidSection.contains("رهبر شهید"))
        assertTrue(parsed.khomeiniSection.contains("وحدت کلمه"))
        assertNull(parseThreeCategoryAiAnswer("پاسخ معمولی بدون سرفصل"))
    }

    @Test
    fun `ai pin accepts latin persian and arabic 8888 and rejects invalid pins`() {
        assertTrue(verifyAiPin("8888"))
        assertTrue(verifyAiPin("۸۸۸۸"))
        assertTrue(verifyAiPin(" ٨٨٨٨ "))
        assertFalse(verifyAiPin("8887"))
        assertFalse(verifyAiPin("1234"))
        assertFalse(verifyAiPin(""))
    }

    @Test
    fun `archive path guard blocks zip slip and floatSamplesToPcm16 converts accurately`() {
        val dest = File("/tmp/piper_test_dir")
        assertTrue(isSafeArchiveEntryPath(dest, "vits-piper/fa_IR-amir-medium.onnx"))
        assertTrue(isSafeArchiveEntryPath(dest, "tokens.txt"))
        assertFalse(isSafeArchiveEntryPath(dest, "../evil.so"))
        assertFalse(isSafeArchiveEntryPath(dest, "sub/../../evil.txt"))
        assertFalse(isSafeArchiveEntryPath(dest, ""))
        assertFalse(isSafeArchiveEntryPath(dest, "bad\u0000name"))

        val pcm = floatSamplesToPcm16(floatArrayOf(0f, 1f, -1f, 2f))
        assertEquals(8, pcm.size)
        fun readShortLE(offset: Int): Int =
            ((pcm[offset].toInt() and 0xFF) or (pcm[offset + 1].toInt() shl 8))
        assertEquals(0, readShortLE(0))
        assertEquals(32767, readShortLE(2))
        assertEquals(-32767, readShortLE(4))
        assertEquals(32767, readShortLE(6))
    }

    @Test
    fun `edge gec token v2 matches upstream vector and binary framing parses cleanly`() {
        val token = EdgeGecTokenV2.generate(1700000000.0)
        assertEquals(
            "2CD23A2CA0B2595A-F3C846C370E05F9CC83ACC5F995C5F5D87A4D0F14CE8936A0F902E64099E38A2",
            token
        )

        // Binary audio frame: 2-byte big-endian header length + header + mp3 payload
        val header = "X-RequestId:abc\r\nContent-Type:audio/mpeg\r\nPath:audio\r\n".toByteArray(Charsets.UTF_8)
        val payload = byteArrayOf(0x49, 0x44, 0x33, 0x04, 0x00, 0x01)
        val frame = ByteArray(2 + header.size + payload.size).apply {
            this[0] = ((header.size ushr 8) and 0xFF).toByte()
            this[1] = (header.size and 0xFF).toByte()
            System.arraycopy(header, 0, this, 2, header.size)
            System.arraycopy(payload, 0, this, 2 + header.size, payload.size)
        }
        val parsedAudio = parseEdgeAudioBinaryFrame(frame)
        assertNotNull(parsedAudio)
        assertEquals(payload.toList(), parsedAudio!!.toList())

        // Non-audio metadata frame and truncated frame rejected
        val nonAudioHeader = "X-RequestId:abc\r\nPath:audio.metadata\r\n".toByteArray(Charsets.UTF_8)
        val nonAudioFrame = ByteArray(2 + nonAudioHeader.size + 4).apply {
            this[0] = ((nonAudioHeader.size ushr 8) and 0xFF).toByte()
            this[1] = (nonAudioHeader.size and 0xFF).toByte()
            System.arraycopy(nonAudioHeader, 0, this, 2, nonAudioHeader.size)
        }
        assertNull(parseEdgeAudioBinaryFrame(nonAudioFrame))
        assertNull(parseEdgeAudioBinaryFrame(byteArrayOf(0, 10, 1, 2)))

        // SSML escapes XML special chars and embeds selected Edge voice
        assertEquals("A &amp; B &lt;C&gt; &quot;D&quot; &apos;E&apos;", escapeXmlForSsml("A & B <C> \"D\" 'E'"))
        val ssml = buildEdgeSsml("سلام & درود <آزمایشی>", EdgeVoiceOption.DILARA, ratePercent = 10)
        assertTrue(ssml.contains("fa-IR-DilaraNeural"))
        assertTrue(ssml.contains("rate='+10%'"))
        assertTrue(ssml.contains("&amp;"))
        assertTrue(ssml.contains("&lt;آزمایشی&gt;"))

        // TtsEngineMode keeps exactly 3 engines and migrates legacy keys safely
        assertEquals(
            listOf(TtsEngineMode.PIPER_OFFLINE, TtsEngineMode.EDGE_ONLINE, TtsEngineMode.GEMINI_ONLINE),
            TtsEngineMode.entries
        )
        assertEquals(TtsEngineMode.EDGE_ONLINE, TtsEngineMode.fromKey("EDGE_ONLINE"))
        assertEquals(TtsEngineMode.GEMINI_ONLINE, TtsEngineMode.fromKey("GEMINI_ONLINE"))
        assertEquals(TtsEngineMode.PIPER_OFFLINE, TtsEngineMode.fromKey("PIPER_OFFLINE"))
        assertEquals(TtsEngineMode.PIPER_OFFLINE, TtsEngineMode.fromKey("AUTO"))
        assertEquals(TtsEngineMode.PIPER_OFFLINE, TtsEngineMode.fromKey("DEVICE_TTS"))
        assertEquals(TtsEngineMode.PIPER_OFFLINE, TtsEngineMode.fromKey(null))

        // Edge voice lookup
        assertEquals(EdgeVoiceOption.FARID, EdgeVoiceOption.fromName(null))
        assertEquals(EdgeVoiceOption.DILARA, EdgeVoiceOption.fromName("fa-IR-DilaraNeural"))

        // Edge error message is clean Persian and does not demand VPN
        val edgeErr = formatTtsError(
            IllegalStateException("<html>Error 403</html>"),
            isEdgeEngine = true
        )
        assertFalse(edgeErr.contains("<html", ignoreCase = true))
        assertFalse(edgeErr.contains("فیلترشکن"))
    }

    @Test
    fun `ai quote profile scales with model and level and auto sync throttles to 30 minutes`() {
        val liteMinimal = AiModelOption.FLASH_LITE.quoteProfile(AiAccuracyLevel.MINIMAL)
        val liteLow = AiModelOption.FLASH_LITE.quoteProfile(AiAccuracyLevel.LOW)
        val flashMed = AiModelOption.FLASH_38.quoteProfile(AiAccuracyLevel.MEDIUM)
        val hydroHigh = AiModelOption.HYDROGEN.quoteProfile(AiAccuracyLevel.HIGH)

        assertTrue(liteMinimal.maxContextChars < liteLow.maxContextChars)
        assertTrue(liteLow.maxContextChars < flashMed.maxContextChars)
        assertTrue(flashMed.maxContextChars < hydroHigh.maxContextChars)
        assertTrue(liteMinimal.maxMessages < hydroHigh.maxMessages)
        assertTrue(liteMinimal.timeoutMs < hydroHigh.timeoutMs)

        val t0 = 1_700_000_000_000L
        assertTrue(SyncCoordinator.shouldRunAutoSync(hasRunInitialAutoSync = false, lastAutoCheckAtMs = 0L, nowMs = t0))
        assertFalse(SyncCoordinator.shouldRunAutoSync(hasRunInitialAutoSync = true, lastAutoCheckAtMs = t0, nowMs = t0 + 60_000L))
        assertFalse(SyncCoordinator.shouldRunAutoSync(hasRunInitialAutoSync = true, lastAutoCheckAtMs = t0, nowMs = t0 + SyncCoordinator.AUTO_SYNC_INTERVAL_MS - 1L))
        assertTrue(SyncCoordinator.shouldRunAutoSync(hasRunInitialAutoSync = true, lastAutoCheckAtMs = t0, nowMs = t0 + SyncCoordinator.AUTO_SYNC_INTERVAL_MS))
    }
}
