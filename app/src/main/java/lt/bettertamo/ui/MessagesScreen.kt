@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package lt.bettertamo.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.ReplyAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lt.bettertamo.data.*
import java.net.URI
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.net.ssl.HttpsURLConnection

private val clock = DateTimeFormatter.ofPattern("HH:mm")
private val monthDay = DateTimeFormatter.ofPattern("MM.dd")
private val fullDate = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private fun messageDate(value: LocalDateTime?): String {
    value ?: return ""
    val today = LocalDate.now()
    return when {
        value.toLocalDate() == today -> value.format(clock)
        value.toLocalDate() == today.minusDays(1) -> "Vakar"
        value.toLocalDate().isAfter(today.minusDays(7)) -> "${dayShort[value.dayOfWeek.value - 1]} ${value.format(clock)}"
        value.year == today.year -> value.format(monthDay)
        else -> value.toLocalDate().toString()
    }
}

private fun avatarInitials(header: MessageHeader) =
    header.avatar.ifBlank { header.person.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) } }

@Composable
private fun starTint() = if (isDarkTheme) Color(0xFFF5B301) else Color(0xFFD49200)

@Composable
private fun Avatar(text: String, highlighted: Boolean, size: androidx.compose.ui.unit.Dp = 40.dp, tamoLogo: Boolean = false) {
    if (tamoLogo) return Image(painterResource(lt.bettertamo.R.drawable.ic_tamo_logo), "TAMO", Modifier.size(size))
    Surface(shape = CircleShape, color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) { Text(text.take(2).uppercase().ifBlank { "T" }, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
fun MessagesScreen(open: (String) -> Unit) {
    val vm = LocalPlanner.current
    val messages by vm.messages.collectAsStateWithLifecycle()
    val end by vm.messagesEnd.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val loaded by vm.loadedRequests.collectAsStateWithLifecycle()
    var folderName by rememberSaveable { mutableStateOf(MessageFolder.RECEIVED.name) }
    val folder = MessageFolder.valueOf(folderName)
    var search by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val identity = "$folder:$query"
    val selectable = folder == MessageFolder.RECEIVED || folder == MessageFolder.STARRED || folder == MessageFolder.DELETED
    var selectedSids by remember(identity) { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    BackHandler(selectedSids.isNotEmpty()) { selectedSids = emptySet() }
    RefreshOnResume(identity) { vm.loadMessages(folder, query) }
    val shown = messages.takeIf { loaded["messages"] == identity }.orEmpty()
    val complete = readComplete("messages", identity)
    val list = rememberLazyListState()
    OnTabReselect { list.animateScrollToItem(0) }
    val nearEnd by remember { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= list.layoutInfo.totalItemsCount - 5 } == true } }
    LaunchedEffect(nearEnd, shown.size) { if (nearEnd && shown.isNotEmpty() && !end) vm.loadMoreMessages() }
    val selected = shown.filter { it.sid in selectedSids }
    if (confirmDelete) DeleteDialog(selected.size, restorable = true, dismiss = { confirmDelete = false }) { vm.deleteMessages(selected); selectedSids = emptySet() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(if (selected.isEmpty()) "Pranešimai" else "Pasirinkta: ${selected.size}", back = if (selected.isEmpty()) null else ({ selectedSids = emptySet() }), actions = {
                if (selected.isEmpty()) IconButton(onClick = { searching = !searching; if (!searching && query.isNotEmpty()) { search = ""; query = "" } }) {
                    Icon(if (searching) Icons.Outlined.SearchOff else Icons.Outlined.Search, if (searching) "Uždaryti paiešką" else "Ieškoti")
                } else if (folder == MessageFolder.DELETED) IconButton(onClick = { vm.restoreMessages(selected); selectedSids = emptySet() }) {
                    Icon(Icons.Outlined.RestoreFromTrash, "Atkurti")
                } else {
                    val unread = selected.any { !it.read }
                    IconButton(onClick = { vm.markMessages(selected, read = unread); selectedSids = emptySet() }) {
                        Icon(if (unread) Icons.Outlined.MarkEmailRead else Icons.Outlined.MarkEmailUnread, if (unread) "Pažymėti kaip skaitytus" else "Pažymėti kaip neskaitytus")
                    }
                    if (selected.all { it.closable }) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Ištrinti") }
                }
            }) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        Surface(onClick = { menu = true }, shape = CircleShape, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.1f).compositeOver(MaterialTheme.colorScheme.primaryContainer)) {
                            Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(folderIcon(folder), null, Modifier.size(18.dp))
                                Text(folder.title, style = MaterialTheme.typography.titleSmall)
                                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp))
                            }
                        }
                        DropdownMenu(menu, { menu = false }) {
                            MessageFolder.entries.forEach { item ->
                                DropdownMenuItem(text = { Text(item.title) }, leadingIcon = { Icon(folderIcon(item), null) }, onClick = { folderName = item.name; menu = false },
                                    trailingIcon = if (item == folder) ({ Icon(Icons.Outlined.Check, null) }) else null)
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    val unread = shown.count { !it.read }
                    if (folder == MessageFolder.RECEIVED && unread > 0) Text("Neperskaityti: $unread", style = MaterialTheme.typography.labelLarge)
                }
                if (searching) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), singleLine = true,
                    placeholder = { Text("Ieškoti pranešimuose") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (search.isNotEmpty()) IconButton(onClick = { search = ""; query = "" }) { Icon(Icons.Outlined.Close, "Išvalyti") } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { query = search.trim() }), shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface))
            }
            ReadStatus("messages", showProgress = false) { vm.loadMessages(folder, query, true) }
            PullToRefreshBox(isRefreshing = "messages" in loading, onRefresh = { vm.loadMessages(folder, query, true) }, modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listTopAnchor()
                    if (complete && shown.isEmpty()) item {
                        EmptyPanel(Icons.Outlined.Inbox, if (query.isNotEmpty()) "Nieko nerasta" else "Pranešimų nėra", if (query.isNotEmpty()) "Pabandyk kitą paieškos žodį." else "Šiame aplanke pranešimų nėra.")
                    }
                    items(shown, key = { it.sid }) { header ->
                        val toggle = { selectedSids = if (header.sid in selectedSids) selectedSids - header.sid else selectedSids + header.sid }
                        MessageRow(header, header.sid in selectedSids, { if (selectedSids.isNotEmpty()) toggle() else open("message:${header.sid}") }, toggle.takeIf { selectable }) { vm.starMessage(header) }
                    }
                    if ("messages-more" in loading) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) } }
                }
            }
        }
        if (selected.isEmpty()) ExtendedFloatingActionButton(onClick = { open("compose:/Messages/New") }, icon = { Icon(Icons.Outlined.Edit, null) }, text = { Text("Rašyti") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp), expanded = !list.canScrollBackward)
    }
}

private fun folderIcon(folder: MessageFolder) = when (folder) {
    MessageFolder.RECEIVED -> Icons.Outlined.Inbox
    MessageFolder.STARRED -> Icons.Outlined.StarOutline
    MessageFolder.SENT -> Icons.AutoMirrored.Outlined.Send
    MessageFolder.GROUP -> Icons.Outlined.Groups
    MessageFolder.DELETED -> Icons.Outlined.Delete
}

@Composable
private fun MessageRow(header: MessageHeader, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?, onStar: () -> Unit) {
    val unread = !header.read
    val shape = RoundedCornerShape(16.dp)
    val container = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        unread -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    Card(shape = shape, colors = CardDefaults.cardColors(containerColor = container), modifier = Modifier.clip(shape).combinedClickable(onLongClickLabel = "Pasirinkti", onLongClick = onLongClick, onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = if (header.sent) 14.dp else 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (selected) Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Check, "Pasirinkta") }
            } else Avatar(avatarInitials(header), unread, tamoLogo = header.tamoLogo)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(header.person, style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    if (header.attachments) Icon(Icons.Outlined.AttachFile, "Yra priedų", Modifier.padding(end = 4.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(messageDate(header.date), style = MaterialTheme.typography.labelMedium, color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (header.important) ImportantMark(MaterialTheme.typography.bodyMedium)
                    Text(header.subject.ifBlank { "(be temos)" }, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (header.sent && header.recipientCount != null && header.readCount != null) Text("Perskaitė ${header.readCount} iš ${header.recipientCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!header.sent) IconButton(onClick = onStar, modifier = Modifier.semantics { contentDescription = if (header.starred) "Nuimti žymę" else "Pažymėti žvaigždute" }) {
                Icon(if (header.starred) Icons.Filled.Star else Icons.Outlined.StarOutline, null, tint = if (header.starred) starTint() else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ImportantMark(style: TextStyle) {
    Text("!", Modifier.clearAndSetSemantics { contentDescription = "Svarbus" }, style = style.copy(fontWeight = FontWeight.Black), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun DeleteDialog(count: Int, restorable: Boolean, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (count == 1) "Ištrinti pranešimą?" else "Ištrinti pranešimus ($count)?") },
        text = if (restorable) ({ Text("Juos bus galima atkurti iš aplanko „Ištrinti“.") }) else null,
        confirmButton = { TextButton(onClick = { dismiss(); confirm() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Ištrinti") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Atšaukti") } })
}

private sealed interface BodyPart {
    data class Styled(val text: AnnotatedString) : BodyPart
    data class Picture(val url: String) : BodyPart
}

private val imageTag = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE)
private val imageSource = Regex("\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
private val blockTag = Regex("<(p|br|div|li|table)\\b", RegexOption.IGNORE_CASE)

@Composable
private fun MessageBody(html: String) {
    val linkColor = MaterialTheme.colorScheme.primary
    val parts = remember(html, linkColor) {
        val source = if (blockTag.containsMatchIn(html)) html else html.replace("\n", "<br>")
        val links = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
        val result = mutableListOf<BodyPart>()
        var start = 0
        fun addText(end: Int) {
            val text = AnnotatedString.fromHtml(source.substring(start, end).replace(Regex("</p>\\s*(?=.)"), "</p><br>"), linkStyles = links)
            val first = text.indexOfFirst { !it.isWhitespace() }
            if (first >= 0) result += BodyPart.Styled(text.subSequence(first, text.indexOfLast { !it.isWhitespace() } + 1))
        }
        imageTag.findAll(source).forEach { tag ->
            addText(tag.range.first)
            imageSource.find(tag.value)?.groupValues?.get(1)?.takeIf { it.startsWith("https://") }?.let { result += BodyPart.Picture(it) }
            start = tag.range.last + 1
        }
        addText(source.length)
        result
    }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        parts.forEach { part ->
            when (part) {
                is BodyPart.Styled -> SelectionContainer { Text(part.text, style = MaterialTheme.typography.bodyLarge) }
                is BodyPart.Picture -> RemoteImage(part.url)
            }
        }
    }
}

private val images = LruCache<String, ImageBitmap>(12)

@Composable
private fun RemoteImage(url: String) {
    val image by produceState(images[url], url) {
        if (value == null) value = withContext(Dispatchers.IO) { runCatching { downloadImage(url) }.getOrNull() }?.also { images.put(url, it) }
    }
    image?.let { Image(it, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth) }
}

private fun downloadImage(url: String): ImageBitmap? {
    val connection = URI(url).toURL().openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        if (connection.responseCode !in 200..299) return null
        val bytes = connection.inputStream.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                if (output.size() > 8 * 1024 * 1024) return null
            }
            output.toByteArray()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1200) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    } finally { connection.disconnect() }
}

@Composable
fun MessageScreen(sid: String, back: () -> Unit, open: (String) -> Unit) {
    val vm = LocalPlanner.current
    val messages by vm.messages.collectAsStateWithLifecycle()
    val detail by vm.message.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val header = detail?.header?.takeIf { it.sid == sid } ?: messages.find { it.sid == sid }
    LaunchedEffect(sid) { header?.let(vm::openMessage) ?: back() }
    val current = detail?.takeIf { it.header.sid == sid }
    val uri = LocalUriHandler.current
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && header != null) DeleteDialog(1, restorable = !header.sent, dismiss = { confirmDelete = false }) { vm.deleteMessages(listOf(header)); back() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (header?.sent == true) "Išsiųstas pranešimas" else "Pranešimas", back, actions = {
            if (header != null && !header.sent && !header.deleted) {
                IconButton(onClick = { vm.starMessage(header) }) {
                    Icon(if (header.starred) Icons.Filled.Star else Icons.Outlined.StarOutline, if (header.starred) "Nuimti žymę" else "Pažymėti žvaigždute", tint = if (header.starred) starTint() else MaterialTheme.colorScheme.onPrimaryContainer)
                }
                IconButton(onClick = { vm.markUnread(header); back() }) { Icon(Icons.Outlined.MarkEmailUnread, "Pažymėti kaip neskaitytą") }
            }
            if (header?.deleted == true) IconButton(onClick = { vm.restoreMessages(listOf(header)); back() }) { Icon(Icons.Outlined.RestoreFromTrash, "Atkurti") }
            else if (header?.closable == true) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Ištrinti") }
        })
        ReadStatus("message", showProgress = false) { header?.let(vm::openMessage) }
        if (header == null) return@Column
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (header.important) ImportantMark(MaterialTheme.typography.headlineSmall)
                SelectionContainer { Text(header.subject.ifBlank { "(be temos)" }, style = MaterialTheme.typography.headlineSmall) }
            }
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(avatarInitials(header), false, tamoLogo = header.tamoLogo)
                    Column(Modifier.weight(1f)) {
                        Text(if (header.sent) "Kam: ${header.person}" else header.person, style = MaterialTheme.typography.titleSmall)
                        if (header.personTitle.isNotBlank()) Text(header.personTitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        current?.recipientCount?.takeIf { !header.sent && it > 1 }?.let { Text("Visi gavėjai: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Text(header.date?.format(fullDate).orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!header.sent && header.replyMode == 0) Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Info, null)
                    Text("Į šį pranešimą nėra galimybės atsakyti, nes siuntėjas pasirinko tokį nustatymą.", style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (current == null) {
                if ("message" in loading) Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) { MessageBody(current.body) }
                if (current.files.isNotEmpty()) {
                    val opening by vm.openingFile.collectAsStateWithLifecycle()
                    Text("Priedai", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    current.files.forEach { file ->
                        Surface(onClick = { vm.openFile(file) }, enabled = opening == null, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Outlined.AttachFile, null, tint = MaterialTheme.colorScheme.primary)
                                Text(file.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (opening == file.sid) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Download, "Atsisiųsti")
                            }
                        }
                    }
                }
                if (header.sent && current.recipients.isNotEmpty()) {
                    Text("Gavėjai", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        current.recipients.forEach { SmallTag(it, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer) }
                    }
                }
            }
        }
        if (!header.sent && header.replyMode >= 1) Column {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { open("compose:/Messages/Reply/${header.id}") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Outlined.Reply, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Atsakyti")
                    }
                    if (header.replyMode == 2) OutlinedButton(onClick = { open("compose:/Messages/ReplyAll/${header.id}") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Outlined.ReplyAll, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Visiems")
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

@Composable
fun ComposeMessageScreen(route: String, back: () -> Unit) {
    val vm = LocalPlanner.current
    val holder = remember(route) { WebHolder() }
    DisposableEffect(holder) { onDispose { holder.destroy() } }
    val title = when {
        route.contains("ReplyAll") -> "Atsakyti visiems"
        route.contains("Reply") -> "Atsakyti"
        else -> "Naujas pranešimas"
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, back)
        TamoWebContent(holder, "/goto/bendrauk", Modifier.weight(1f), then = "https://bendrauk.tamo.lt$route", onLeave = {
            vm.loadMessages(MessageFolder.RECEIVED, "", true)
            back()
        })
    }
}
