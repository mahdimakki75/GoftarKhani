package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.PersianDigits
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.launch

private data class OnboardingSlide(
    val icon: ImageVector,
    val title: String,
    val body: String,
    val tipText: String
)

private val onboardingSlides = listOf(
    OnboardingSlide(
        icon = Icons.Filled.MenuBook,
        title = "کتابخانه و مطالعهٔ کاملاً آفلاین",
        body = "دفعهٔ اول وقتی اینترنت متصل است، برنامه همهٔ پیام‌ها را مستقیم از سایت منبع روی دستگاه شما ذخیره می‌کند. بعد از آن بدون نیاز به اینترنت می‌توانید همهٔ پیام‌ها را به تفکیک سال و فصل بخوانید. بالای تاریخ هر پیام شمارهٔ ترتیبی آن و زیر تاریخ تیک کوچک خوانده‌شدن نمایش داده می‌شود.",
        tipText = "از فهرست کشویی «فهرست کامل پیام‌ها» در ابتدای کتابخانه سریع‌تر پیام‌ها را ببینید. ثبت «خوانده شد» فقط به‌صورت دستی انجام می‌شود."
    ),
    OnboardingSlide(
        icon = Icons.Filled.FormatUnderlined,
        title = "انتخاب متن، هایلایت و زیرخط",
        body = "در حالت عادی، انگشتتان را روی کلمه‌ای چند لحظه نگه دارید و محدوده را بکشید تا نوار انتخاب ظاهر شود. با یک ضربه می‌توانید رنگ هایلایت، زیرخط، یادداشت یا کپی بزنید و با دکمه‌های «کل جمله» یا «کل بند» محدوده را سریع انتخاب کنید.",
        tipText = "اگر عنوان پیامی اشتباه بود، با آیکون ویرایش کنار عنوان آن را اصلاح کنید."
    ),
    OnboardingSlide(
        icon = Icons.Filled.Draw,
        title = "حالت قلم هایلایت، اسکرول و بازگردانی",
        body = "اگر با تبلت و قلم کار می‌کنید، کافی است مستقیم با قلم روی متن خط بکشید تا هایلایت شود. در حالت قلم، برای حرکت در صفحه با انگشت عمودی (بالا و پایین) اسکرول کنید و فقط با کشیدن افقی روی متن هایلایت بزنید.",
        tipText = "با دکمهٔ بازگردانی (Undo) در بالای صفحه یا گوشهٔ پایین می‌توانید هر هایلایت یا حذف اشتباهی را پله‌به‌پله به حالت قبل برگردانید."
    ),
    OnboardingSlide(
        icon = Icons.Filled.Share,
        title = "حذف هایلایت و ارسال خروجی زیبا",
        body = "هر زمان خواستید هایلایت یا خط زیر متنی را پاک کنید یا رنگش را عوض کنید، فقط روی همان قسمت در متن ضربه بزنید تا نوار عملیات با دکمهٔ «حذف» باز شود. در انتهای هر پیام هم دکمهٔ «ارسال هایلایت‌ها» یک متن منسجم و آمادهٔ ارسال از همهٔ علامت‌گذاری‌های شما می‌سازد.",
        tipText = "هر هایلایت را هم می‌توانید به‌صورت تکی با آیکون اشتراک‌گذاری بفرستید."
    ),
    OnboardingSlide(
        icon = Icons.Filled.Search,
        title = "جست‌وجوی آفلاین و تب یادداشت‌ها",
        body = "در تب جست‌وجو می‌توانید هر واژه یا عبارتی را حتی بدون اینترنت پیدا کنید. با زدن روی نتیجه، پیام دقیقاً روی همان عبارت باز می‌شود و چند ثانیه برجسته می‌شود. نشان‌ها، هایلایت‌ها، زیرخط‌ها و یادداشت‌ها همگی در یک تب با فیلترهای جداگانه در دسترس‌اند.",
        tipText = "جست‌وجو تفاوت نیم‌فاصله، «ي/ی» و اعداد فارسی و انگلیسی را خودکار درک می‌کند."
    ),
    OnboardingSlide(
        icon = Icons.Filled.Headphones,
        title = "خوانش صوتی فارسی و اندازهٔ متن",
        body = "در صفحهٔ مطالعه روی آیکون هدفون یا «شنیدن پیام» بزنید تا متن جمله‌به‌جمله با هایلایت زندهٔ جملهٔ در حال پخش خوانده شود. می‌توانید از صدای فارسی دستگاه یا خوانش طبیعی آنلاین هوش مصنوعی (در صورت اتصال اینترنت و فیلترشکن مناسب) استفاده کنید.",
        tipText = "در تنظیمات می‌توانید اندازهٔ متن منوهای برنامه را جدا از اندازهٔ متن پیام‌ها کوچک و بزرگ کنید."
    ),
    OnboardingSlide(
        icon = Icons.Filled.AutoAwesome,
        title = "ورود با جیمیل، هوش مصنوعی و پشتیبان‌گیری",
        body = "در تنظیمات می‌توانید حساب گوگل (جیمیل) خود را متصل کنید تا از هایلایت‌ها، یادداشت‌ها، نشان‌ها و پیشرفت مطالعه به‌صورت خودکار پشتیبان ابری خصوصی گرفته شود. در تب هوش مصنوعی نیز می‌توانید از پیام‌های ذخیره‌شده پرسش بپرسید و پاسخ‌های مهم را در آرشیو نگه دارید.",
        tipText = "توجه مهم: برای ورود به حساب جیمیل و همچنین استفاده از تب هوش مصنوعی (و خوانش آنلاین هوش مصنوعی)، لازم است فیلترشکن مناسب جهت استفاده از سرویس‌های گوگل روی گوشی خود فعال کنید."
    )
)

@Composable
fun OnboardingScreen(
    onComplete: (dontShowAgain: Boolean) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val pagerState = rememberPagerState(pageCount = { onboardingSlides.size })
    val scope = rememberCoroutineScope()
    var dontShowAgain by rememberSaveable { mutableStateOf(true) }

    val isLastPage = pagerState.currentPage == onboardingSlides.lastIndex

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("onboarding_screen")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with step counter + prominent Skip button
            Row(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = "آموزش ${PersianDigits.toPersian(pagerState.currentPage + 1)} از ${PersianDigits.toPersian(onboardingSlides.size)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.testTag("onboarding_skip_button")
                ) {
                    Text(
                        text = "رد شدن",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Slides Pager
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                val slide = onboardingSlides[page]
                OnboardingSlideContent(slide = slide, accentGold = tokens.accentGold)
            }

            // Bottom Controls: Dots + Don't show again checkbox + Prev / Next
            Column(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Page indicator dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(onboardingSlides.size) { index ->
                        val active = index == pagerState.currentPage
                        val color by animateColorAsState(
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            label = "dotColor"
                        )
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (active) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                    }
                }

                // Explicit "Don't show again" toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.testTag("onboarding_dont_show_row")
                ) {
                    Checkbox(
                        checked = dontShowAgain,
                        onCheckedChange = { dontShowAgain = it }
                    )
                    Text(
                        text = "در ورودهای بعدی دیگر نمایش نده",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pagerState.currentPage > 0) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                                }
                            },
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.height(50.dp).testTag("onboarding_prev_button")
                        ) {
                            Text("قبلی")
                        }
                    }

                    Button(
                        onClick = {
                            if (isLastPage) {
                                onComplete(dontShowAgain)
                            } else {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        },
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag(if (isLastPage) "onboarding_finish_button" else "onboarding_next_button")
                    ) {
                        if (isLastPage) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("شروع مطالعه", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        } else {
                            Text("بعدی", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingSlideContent(
    slide: OnboardingSlide,
    accentGold: Color
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                border = BorderStroke(1.5.dp, accentGold.copy(alpha = 0.45f)),
                modifier = Modifier.size(88.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = slide.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(42.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = slide.title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = slide.body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, accentGold.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = slide.tipText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
    }
}
