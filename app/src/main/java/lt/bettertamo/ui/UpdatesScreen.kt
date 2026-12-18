@file:OptIn(ExperimentalMaterial3Api::class)

package lt.bettertamo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import lt.bettertamo.data.DiaryEntry
import lt.bettertamo.data.DiaryKind
import lt.bettertamo.data.NoticeKind
import lt.bettertamo.data.SchoolNotice
import lt.bettertamo.data.dayShort
import lt.bettertamo.data.diaryEntry
import lt.bettertamo.data.lessonLabel
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val remarkKinds = setOf(NoticeKind.PRAISE, NoticeKind.REMARK, NoticeKind.COMMENT)

@Composable
fun EventsScreen(openEntry: (DiaryEntry) -> Unit) {
    val vm = LocalPlanner.current
    val feed by vm.feed.collectAsStateWithLifecycle()
    val remarks by vm.remarks.collectAsStateWithLifecycle()
    val loaded by vm.loadedRequests.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val errors by vm.readErrors.collectAsStateWithLifecycle()
    val pager = rememberPagerState { 4 }
    val scope = rememberCoroutineScope()
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = YearMonth.parse(monthText)
    RefreshOnResume(Unit) { vm.loadFeed() }
    if (pager.settledPage == 3) RefreshOnResume(month) { vm.loadRemarks(month) }
    val remarksReady = loaded["remarks"] == month.toString()
    val remarksUnavailable = "remarks" in errors && !remarksReady
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Naujausi įvykiai") {
            HeaderFilters(listOf("Visi", "Pažymiai", "Namų darbai", "Pastabos").map { it to null }, pager.targetPage) { scope.launch { pager.animateScrollToPage(it) } }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 16.dp) { filter ->
            val remarkView = filter == 3
            val items = when (filter) {
                1 -> feed.filter { it.kind == NoticeKind.GRADE || it.kind == NoticeKind.FORMATIVE }
                2 -> feed.filter { it.kind == NoticeKind.HOMEWORK }
                3 -> if (remarksUnavailable) feed.filter { it.kind in remarkKinds } else remarks.takeIf { remarksReady }.orEmpty()
                else -> feed
            }
            val channel = if (remarkView) "remarks" else "feed"
            val complete = if (remarkView) remarksReady && "remarks" !in loading else loaded["feed"] == "feed" && "feed" !in loading
            fun refresh() = if (remarkView) vm.loadRemarks(month, true) else vm.loadFeed(true)
            val list = rememberLazyListState()
            OnTabReselect { list.animateScrollToItem(0) }
            Column(Modifier.fillMaxSize()) {
                if (remarkView) MonthNavigation(month, { monthText = it.toString() }, { vm.loadRemarks(month, true) }, "Atnaujinti pastabas")
                ReadStatus(channel, showProgress = false) { refresh() }
                PullToRefreshBox(isRefreshing = channel in loading, onRefresh = { refresh() }, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(Modifier.fillMaxSize().semantics {
                        customActions = listOf(CustomAccessibilityAction("Atnaujinti įvykius") { refresh(); true })
                    }, state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listTopAnchor()
                        items.groupBy { it.date }.entries.sortedByDescending { it.key }.forEach { (date, entries) ->
                            if (date != null) item("day-$date") { DayHeading(date) }
                            items(entries, key = { it.id }) { notice -> NoticeRow(notice, onClick = notice.diaryEntry()?.let { entry -> { openEntry(entry) } }) }
                        }
                        if (items.isEmpty() && complete) item {
                            EmptyPanel(Icons.Outlined.NotificationsNone, "Įrašų nėra", when (filter) {
                                1 -> "Naujausių pažymių nėra."
                                2 -> "Naujų namų darbų nėra."
                                3 -> "Šį mėnesį pagyrimų ir pastabų nėra."
                                else -> "Naujausių įvykių sąrašas tuščias."
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NoticeRow(notice: SchoolNotice, showDate: Boolean = false, onClick: (() -> Unit)? = null) {
    val format = DateTimeFormatter.ofPattern("MM.dd")
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val marked = notice.kind in setOf(NoticeKind.GRADE, NoticeKind.FORMATIVE, NoticeKind.ATTENDANCE)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = shape, modifier = if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) { NoticeMark(notice) }
            VerticalDivider(Modifier.fillMaxHeight().heightIn(min = 28.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (notice.subject.isNotBlank()) Text(notice.subject, style = MaterialTheme.typography.titleMedium)
                val date = notice.date?.takeIf { showDate }?.let { "${it.format(format)} ${dayShort[it.dayOfWeek.value - 1]}" }
                val value = notice.value.takeIf { notice.kind in remarkKinds && it.isNotBlank() }
                if (value != null || date != null) Row {
                    value?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = noticeColor(notice.kind)) }
                    date?.let { Text(if (value != null) " · $it" else it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (notice.teacher.isNotBlank()) Text(notice.teacher, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val entered = listOf("Įrašyta", notice.time).filter { it.isNotBlank() }.joinToString(" ")
                val intoLesson = notice.lessonDate?.let { "$entered į ${lessonLabel(it)}" }
                val text = when (notice.kind) {
                    NoticeKind.GRADE -> intoLesson.orEmpty()
                    NoticeKind.ATTENDANCE -> intoLesson ?: attendanceLabel(notice.value)
                    NoticeKind.FORMATIVE -> listOfNotNull(listOf("Kaupiamasis", notice.text).filter { it.isNotBlank() }.joinToString(" · "), intoLesson).joinToString("\n")
                    else -> notice.text
                }
                if (text.isNotBlank()) LinkedText(text, style = MaterialTheme.typography.bodyMedium, color = if (marked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                val footer = listOfNotNull(entered.takeIf { notice.time.isNotBlank() && (!marked || intoLesson == null) }, notice.deadline?.let { "Atlikti iki ${it.format(format)}" })
                if (footer.isNotEmpty()) Text(footer.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NoticeMark(notice: SchoolNotice) {
    when (notice.kind) {
        NoticeKind.GRADE -> MarkBadge(notice.value, DiaryKind.GRADE)
        NoticeKind.FORMATIVE -> MarkBadge(notice.value, DiaryKind.FORMATIVE)
        NoticeKind.ATTENDANCE -> MarkBadge(notice.value, DiaryKind.ATTENDANCE)
        NoticeKind.HOMEWORK -> HomeworkChip(due = true)
        NoticeKind.PRAISE -> Icon(Icons.Outlined.MarkChatRead, "Pagyrimas", tint = noticeColor(notice.kind))
        NoticeKind.REMARK -> Icon(Icons.Outlined.Feedback, "Pastaba", tint = noticeColor(notice.kind))
        NoticeKind.COMMENT -> Icon(Icons.AutoMirrored.Outlined.Chat, "Komentaras", tint = noticeColor(notice.kind))
        NoticeKind.OTHER -> Icon(Icons.Outlined.Notifications, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun noticeColor(kind: NoticeKind) = when (kind) {
    NoticeKind.PRAISE -> StatusColors.good
    NoticeKind.REMARK -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}
