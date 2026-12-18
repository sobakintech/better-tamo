@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package lt.bettertamo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import lt.bettertamo.data.*
import java.util.UUID

@Composable
fun RuleEditor(subjectId: String, existing: LessonRule?, seedLesson: Lesson?, rules: List<LessonRule>, onDismiss: () -> Unit, onSave: (LessonRule) -> Unit, onDelete: (String) -> Unit, savedSources: List<RuleSource> = emptyList()) {
    val source = LocalSchoolData.current.lessons + savedSources.map { it.lesson() }
    val lessons = remember(subjectId, source) {
        source.filter { it.subjectId == subjectId && it.canRename }.distinctBy { it.slotKey to it.teacherId }.sortedWith(compareBy({ it.weekday }, { it.slot }))
    }
    val teachers = lessons.filter { it.teacherId.isNotBlank() }.distinctBy { it.teacherId }
    val others = rules.filter { it.id != existing?.id && it.subjectId == subjectId }
    fun teacherTaken(id: String) = others.firstOrNull { it.mode == MatchMode.TEACHER && it.teacherId == id }?.name
    fun slotTaken(key: String) = others.firstOrNull { it.mode == MatchMode.SLOTS && key in it.slots }?.name
    val freeTeacher = remember { (listOfNotNull(seedLesson) + teachers).map { it.teacherId }.firstOrNull { it.isNotBlank() && teacherTaken(it) == null } }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var modeName by rememberSaveable { mutableStateOf((existing?.mode ?: if (freeTeacher != null) MatchMode.TEACHER else MatchMode.SLOTS).name) }
    var slots by rememberSaveable { mutableStateOf(existing?.slots?.toList() ?: listOfNotNull(seedLesson?.slotKey?.takeIf { slotTaken(it) == null })) }
    var teacher by rememberSaveable { mutableStateOf(existing?.teacherId?.ifBlank { null } ?: freeTeacher.orEmpty()) }
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    val mode = MatchMode.valueOf(modeName)
    val rule = LessonRule(id, subjectId, name.trim(), mode, slots.toSet(), teacher)
    val matches = lessons.filter { rule.matches(it) }
    var confirmDelete by remember { mutableStateOf(false) }

    EditorFrame(if (existing == null) "Pervadinti pamokas" else "Keisti pavadinimą", lessons.firstOrNull()?.subject, onDismiss,
        saveEnabled = validRule(rule) && (matches.isNotEmpty() || existing != null) && !ruleConflict(rule, rules),
        onSave = { onSave(rule) },
        onDelete = if (existing != null) ({ confirmDelete = true }) else null,
    ) {
        EditorField(name, { if (it.length <= 60) name = it }, "Naujas pavadinimas", "Pvz., Biologija", supporting = "Matysis tvarkaraštyje, namų darbuose ir pažymiuose.")
        MenuGroup("Kurias pamokas pervadinti?") {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)) {
                listOf(MatchMode.TEACHER to "Pagal mokytoją", MatchMode.SLOTS to "Pagal laiką").forEachIndexed { index, (value, label) ->
                    SegmentedButton(selected = mode == value, onClick = { modeName = value.name }, shape = SegmentedButtonDefaults.itemShape(index, 2)) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (mode == MatchMode.TEACHER) {
                if (teachers.isEmpty()) EditorHint("Šio dalyko mokytojų duomenų nerasta.")
                Column(Modifier.selectableGroup()) {
                    teachers.forEach { lesson ->
                        val taken = teacherTaken(lesson.teacherId)
                        val selected = teacher == lesson.teacherId
                        OptionRow(lesson.teacher, slotSummary(lessons.filter { it.teacherId == lesson.teacherId && it.slot > 0 }.map { it.slotKey }.distinct()), taken,
                            Modifier.selectable(selected, enabled = taken == null, role = Role.RadioButton) { teacher = lesson.teacherId }) {
                            RadioButton(selected, null, enabled = taken == null)
                        }
                    }
                }
                if (matches.any { lesson -> slotTaken(lesson.slotKey) != null }) EditorHint("Pagal laiką pervadintos pamokos išlaikys savo pavadinimą.")
            } else {
                val keys = (lessons.filter { it.slot in 1..30 }.map { it.slotKey } + existing?.slots.orEmpty()).distinct()
                    .sortedWith(compareBy({ it.substringBefore(':').toInt() }, { it.substringAfter(':').toInt() }))
                if (keys.isEmpty()) EditorHint("Šio dalyko pamokų laikų nerasta.")
                keys.forEach { key ->
                    val lesson = lessons.firstOrNull { it.slotKey == key }
                    val taken = slotTaken(key)
                    val selected = key in slots
                    OptionRow("${dayLong[key.substringBefore(':').toInt() - 1]}, ${key.substringAfter(':')} pamoka", listOfNotNull(lesson?.start, lesson?.teacher).filter { it.isNotBlank() }.joinToString(" · "), taken,
                        Modifier.toggleable(selected, enabled = taken == null, role = Role.Checkbox) { slots = if (it) slots + key else slots - key }) {
                        Checkbox(selected, null, enabled = taken == null)
                    }
                }
            }
        }
    }
    if (confirmDelete) DeleteDialog("Pašalinti pavadinimą?", "Pamokos vėl bus rodomos originaliu pavadinimu.", { confirmDelete = false }) { existing?.let { onDelete(it.id) } }
}

@Composable
private fun OptionRow(title: String, subtitle: String, taken: String?, modifier: Modifier, control: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { control() }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (taken == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (taken != null) Text("Jau pervadinta: $taken", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun EditorHint(text: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

@Composable
private fun EditorField(value: String, onChange: (String) -> Unit, label: String, placeholder: String? = null, supporting: String? = null, minLines: Int = 1) =
    OutlinedTextField(value, onChange, label = { Text(label) }, placeholder = placeholder?.let { { Text(it) } }, supportingText = supporting?.let { { Text(it) } },
        singleLine = minLines == 1, minLines = minLines, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest, unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant))

@Composable
fun EventEditor(existing: CustomEvent?, defaultDay: Int, onDismiss: () -> Unit, onSave: (CustomEvent) -> Unit, onDelete: (String) -> Unit, defaultStart: String = "15:10", defaultEnd: String = "15:55", defaultSlot: Int = 0) {
    var title by rememberSaveable { mutableStateOf(existing?.title ?: "") }
    var days by rememberSaveable { mutableStateOf(existing?.weekdays?.toList() ?: listOf(defaultDay)) }
    var start by rememberSaveable { mutableStateOf(existing?.start ?: defaultStart) }
    var end by rememberSaveable { mutableStateOf(existing?.end ?: defaultEnd) }
    val slot = existing?.slot ?: defaultSlot
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var onHolidays by rememberSaveable { mutableStateOf(existing?.onHolidays ?: false) }
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    var pickTime by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val event = CustomEvent(id, title.trim(), days.toSet(), start, end, existing?.room.orEmpty(), note.trim(), slot, onHolidays)

    EditorFrame(when { existing != null -> "Redaguoti įvykį"; slot > 0 -> "Nauja pamoka"; else -> "Naujas įvykis" },
        if (slot > 0) "$slot pamoka · kartojasi kas savaitę" else "Kartojasi kas savaitę", onDismiss, validEvent(event), { onSave(event) },
        onDelete = if (existing != null) ({ confirmDelete = true }) else null,
    ) {
        EditorField(title, { if (it.length <= 80) title = it }, "Pavadinimas", if (slot > 0) "Pvz., Biologijos modulis" else "Pvz., Klasės valandėlė")
        MenuGroup("Savaitės dienos") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                dayShort.forEachIndexed { index, label -> DayToggle(label, dayLong[index], index + 1 in days, Modifier.weight(1f)) { days = if (it) days + (index + 1) else days - (index + 1) } }
            }
            if (days.isEmpty()) EditorHint("Pasirink bent vieną dieną.", MaterialTheme.colorScheme.error)
        }
        MenuGroup("Laikas") {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                TimeField("Pradžia", start, Modifier.weight(1f)) { pickTime = "start" }
                VerticalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
                TimeField("Pabaiga", end, Modifier.weight(1f)) { pickTime = "end" }
            }
            if (end <= start) EditorHint("Pabaiga turi būti vėliau už pradžią.", MaterialTheme.colorScheme.error)
        }
        EditorField(note, { if (it.length <= 1000) note = it }, "Pastaba (nebūtina)", minLines = 2)
        MenuGroup(null) {
            Row(Modifier.fillMaxWidth().toggleable(onHolidays, role = Role.Switch) { onHolidays = it }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Rodyti per atostogas", style = MaterialTheme.typography.bodyLarge)
                    Text("Ir per valstybines šventes, kai pamokų nėra", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = onHolidays, onCheckedChange = null)
            }
        }
    }
    pickTime?.let { which ->
        val initial = (if (which == "start") start else end).split(":")
        val time = rememberTimePickerState(initialHour = initial[0].toInt(), initialMinute = initial[1].toInt(), is24Hour = true)
        AlertDialog(onDismissRequest = { pickTime = null }, title = { Text(if (which == "start") "Pradžia" else "Pabaiga") },
            text = { TimeInput(state = time) },
            confirmButton = { TextButton(onClick = {
                val value = "%02d:%02d".format(time.hour, time.minute)
                if (which == "start") { end = shiftEnd(start, end, value); start = value } else end = value
                pickTime = null
            }) { Text("Pasirinkti") } },
            dismissButton = { TextButton(onClick = { pickTime = null }) { Text("Atšaukti") } },
        )
    }
    if (confirmDelete) DeleteDialog("Pašalinti įvykį?", "Įvykis bus pašalintas iš visų savaičių.", { confirmDelete = false }) { existing?.let { onDelete(it.id) } }
}

@Composable
private fun DayToggle(label: String, name: String, selected: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.height(56.dp).toggleable(selected, interactionSource = null, indication = null, role = Role.Checkbox, onValueChange = onChange).semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = if (selected) colors.primary else colors.surfaceContainerHigh, contentColor = if (selected) colors.onPrimary else colors.onSurfaceVariant, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun TimeField(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun EditorFrame(title: String, subtitle: String?, onDismiss: () -> Unit, saveEnabled: Boolean, onSave: () -> Unit, onDelete: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val lightHeader = MaterialTheme.colorScheme.primaryContainer.luminance() > 0.5f
        val lightBars = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = lightHeader
                    isAppearanceLightNavigationBars = lightBars
                }
            }
        }
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding(),
            topBar = {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp).padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Atšaukti") }
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, "Pašalinti") }
                    }
                }
            },
            bottomBar = {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Button(onClick = onSave, enabled = saveEnabled, modifier = Modifier.widthIn(max = 688.dp).fillMaxWidth().heightIn(min = 52.dp)) { Text("Išsaugoti") }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp), content = content)
            }
        }
    }
}

@Composable
private fun DeleteDialog(title: String, text: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = confirm, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Pašalinti") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Atšaukti") } },
    )
}
