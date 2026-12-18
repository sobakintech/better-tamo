@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package lt.bettertamo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lt.bettertamo.data.*

@Composable
internal fun PersonalizationScreen(state: PlannerState, onRule: (LessonRule) -> Unit, onNewRule: (String) -> Unit, onEvent: (String) -> Unit) {
    val school = LocalSchoolData.current
    val sources = remember(school.lessons, state.ruleSources) { (school.lessons + state.ruleSources.map { it.lesson() }).filter { it.canRename } }
    val subjects = remember(sources) { sources.associate { it.subjectId to it.subject } }
    val rules = remember(state.rules, subjects) { state.rules.sortedWith(compareBy({ subjects[it.subjectId].orEmpty() }, { it.name })) }
    val events = remember(state.events) { state.events.sortedWith(compareBy({ it.weekdays.min() }, { it.start })) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item {
            MenuGroup("Pamokų pavadinimai") {
                rules.forEach { rule ->
                    MenuRow(if (rule.mode == MatchMode.TEACHER) Icons.Outlined.Person else Icons.Outlined.Schedule, rule.name,
                        subtitle = listOfNotNull(subjects[rule.subjectId], ruleSummary(rule, sources)).joinToString(" · "), onClick = { onRule(rule) })
                    MenuDivider()
                }
                AddRow("Pervadinti pamokas", when {
                    sources.isEmpty() -> "Pamokos dar neįkeltos"
                    rules.isEmpty() -> "Pavyzdžiui, Gamtos mokslai → Biologija"
                    else -> null
                }, enabled = sources.isNotEmpty()) { choosing = true }
            }
        }
        item {
            MenuGroup("Mano įvykiai") {
                events.forEach { event ->
                    MenuRow(Icons.Outlined.EditCalendar, event.title, subtitle = eventSummary(event), onClick = { onEvent(event.id) })
                    MenuDivider()
                }
                AddRow("Pridėti įvykį", if (events.isEmpty()) "Būrelis, modulis ar kita, kas kartojasi kas savaitę" else null, Modifier.testTag("add-event")) { onEvent("new") }
            }
        }
    }
    if (choosing) SubjectSheet(sources, state.rules, onDismiss = { choosing = false }) { choosing = false; onNewRule(it) }
}

@Composable
private fun AddRow(title: String, subtitle: String?, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    MenuRow(Icons.Outlined.Add, title, modifier, subtitle = subtitle, tint = color, titleColor = color, onClick = onClick.takeIf { enabled }, trailing = {})
}

@Composable
private fun SubjectSheet(sources: List<Lesson>, rules: List<LessonRule>, onDismiss: () -> Unit, choose: (String) -> Unit) {
    val subjects = remember(sources) { sources.groupBy { it.subjectId }.values.sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale.forLanguageTag("lt"))) { it.first().subject }) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("Kurį dalyką pervadinti?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp).semantics { heading() })
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(subjects, key = { it.first().subjectId }) { lessons ->
                val subject = lessons.first()
                val names = rules.filter { it.subjectId == subject.subjectId }.map { it.name }.distinct().sorted()
                val teachers = lessons.map { it.teacher }.filter { it.isNotBlank() }.distinct()
                Column(Modifier.fillMaxWidth().clickable { choose(subject.subjectId) }.heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 10.dp), verticalArrangement = Arrangement.Center) {
                    Text(subject.subject, style = MaterialTheme.typography.bodyLarge)
                    if (names.isNotEmpty()) Text("Jau pervadinta: ${names.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    else if (teachers.isNotEmpty()) Text(teachers.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun ruleSummary(rule: LessonRule, lessons: List<Lesson>): String = when (rule.mode) {
    MatchMode.TEACHER -> lessons.firstOrNull { it.teacherId == rule.teacherId }?.teacher?.ifBlank { null } ?: "Pagal mokytoją"
    MatchMode.SLOTS -> slotSummary(rule.slots)
}

private fun eventSummary(event: CustomEvent) =
    listOfNotNull(weekdaySummary(event.weekdays), "${event.slot} pamoka".takeIf { event.slot > 0 }, "${event.start}–${event.end}").joinToString(" · ")
