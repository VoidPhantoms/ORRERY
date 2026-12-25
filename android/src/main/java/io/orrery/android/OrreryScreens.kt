package io.orrery.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import io.orrery.android.data.entity.*
import io.orrery.android.data.BackupManager
import io.orrery.android.data.ReportCsvExporter
import io.orrery.android.data.OrreryDatabase
import io.orrery.android.ui.OrreryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

private val ActionPillShape = RoundedCornerShape(999.dp)

@Composable
fun DashboardScreen(vm: OrreryViewModel) {
    val stats by vm.dashboard.collectAsState()
    val loans by vm.activityLoans.collectAsState()
    LaunchedEffect(Unit) { vm.refreshDashboard() }

    val days = remember(loans) {
        val end = LocalDate.now()
        (13 downTo 0).map { end.minusDays(it.toLong()) }
    }
    val issues = remember(loans, days) { days.map { day -> loans.count { it.issuedOn == day.toString() } } }
    val returns = remember(loans, days) { days.map { day -> loans.count { it.returnedOn == day.toString() } } }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Observatory", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Live view of your local library · Offline ready", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Titles", stats?.titleCount?.toString() ?: "—", Modifier.weight(1f))
                StatCard(
                    "Available copies",
                    stats?.let { "${it.availableCopies} / ${it.totalCopies}" } ?: "—",
                    Modifier.weight(1f),
                    MaterialTheme.colorScheme.tertiary
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Active borrowers", stats?.activeBorrowers?.toString() ?: "—", Modifier.weight(1f))
                StatCard("Overdue loans", stats?.overdueLoans?.toString() ?: "—", Modifier.weight(1f), MaterialTheme.colorScheme.secondary)
            }
        }
        item {
            StatCard(
                "Outstanding fines",
                stats?.let { String.format(java.util.Locale.ROOT, "₹%.2f", it.outstandingFinePaise / 100.0) } ?: "—",
                Modifier.fillMaxWidth(),
                MaterialTheme.colorScheme.primary
            )
        }
        item {
            if ((stats?.overdueLoans ?: 0) > 0 || (stats?.dueSoonLoans ?: 0) > 0) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Circulation needs attention", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(
                            listOfNotNull(
                                stats?.overdueLoans?.takeIf { it > 0 }?.let { "$it overdue" },
                                stats?.dueSoonLoans?.takeIf { it > 0 }?.let { "$it due within 3 days" }
                            ).joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }
        item { ActivityChart(issues, returns) }
    }
}

@Composable
private fun ActivityChart(issues: List<Int>, returns: List<Int>) {
    val primary = MaterialTheme.colorScheme.primary
    val returnColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val reveal by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 850),
        label = "activity-chart-reveal"
    )
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Circulation activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Issues and returns · last 14 days", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Canvas(
                Modifier.fillMaxWidth().height(154.dp).graphicsLayer {
                    alpha = reveal
                    translationY = 12f * (1f - reveal)
                }
            ) {
                val inset = 8.dp.toPx()
                val chartWidth = size.width - inset * 2
                val chartHeight = size.height - inset * 2
                val maxValue = maxOf(1, (issues + returns).maxOrNull() ?: 0)
                for (line in 0..3) {
                    val y = inset + chartHeight * line / 3f
                    drawLine(
                        color = gridColor.copy(alpha = 0.18f),
                        start = Offset(inset, y),
                        end = Offset(inset + chartWidth, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                fun pathFor(values: List<Int>): Path {
                    val path = Path()
                    values.forEachIndexed { index, value ->
                        val x = inset + chartWidth * index / (values.size - 1).coerceAtLeast(1)
                        val y = inset + chartHeight - (value.toFloat() / maxValue) * chartHeight
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    return path
                }
                if (issues.isNotEmpty()) drawPath(pathFor(issues), primary, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                if (returns.isNotEmpty()) drawPath(pathFor(returns), returnColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("●", color = primary)
                    Text("Issues", style = MaterialTheme.typography.labelMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("●", color = returnColor)
                    Text("Returns", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (issues.sum() + returns.sum() == 0) {
                Text("No circulation recorded in this period yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier, valueColor: androidx.compose.ui.graphics.Color? = null) {
    Card(modifier.animateContentSize(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) { Text(label, style = MaterialTheme.typography.labelLarge); Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = valueColor ?: MaterialTheme.colorScheme.onSurface) }
    }
}

@Composable
fun BooksScreen(vm: OrreryViewModel) {
    var dialog by remember { mutableStateOf<BookRow?>(null) }
    var adding by remember { mutableStateOf(false) }
    val books by vm.books.collectAsState()
    val query by vm.bookSearchQuery.collectAsState()
    val includeArchived by vm.includeArchivedBooks.collectAsState()
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    Column(Modifier.fillMaxSize().padding(if (wide) 20.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Catalogue", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Book register · search titles, availability and shelf location", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(value = query, onValueChange = vm::setBookSearchQuery, label = { Text("Search title, author, ISBN, shelf…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = { adding = true }, shape = ActionPillShape) { Icon(Icons.Default.Add, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Add title") }
            FilterChip(selected = includeArchived, onClick = { vm.setIncludeArchivedBooks(!includeArchived) }, label = { Text("Include archived") })
        }
        if (wide) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ISBN", Modifier.weight(1.25f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("TITLE", Modifier.weight(1.9f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("AUTHOR", Modifier.weight(1.35f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("PUBLISHER", Modifier.weight(1.25f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("CATEGORY", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("SHELF", Modifier.weight(0.65f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("COPIES", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("STATE", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Spacer(Modifier.width(72.dp))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                items(books, key = { it.id }) { book ->
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable { dialog = book }.padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(book.isbn, Modifier.weight(1.25f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(book.title, Modifier.weight(1.9f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(book.author, Modifier.weight(1.35f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(book.publisher, Modifier.weight(1.25f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(book.category, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(book.shelf, Modifier.weight(0.65f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.secondary, maxLines = 1)
                        Text("${book.availableCopies}/${book.totalCopies}", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = if (book.availableCopies > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error, maxLines = 1)
                        Text(if (book.archived) "ARCHIVED" else "ACTIVE", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = if (book.archived) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary, maxLines = 1)
                        TextButton(onClick = { vm.archiveBook(book.id, !book.archived) }) { Text(if (book.archived) "Restore" else "Archive") }
                    }
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                }
                if (books.isEmpty()) item { EmptyTableState("No books match this search") }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(books, key = { it.id }) { book ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f).clickable { dialog = book }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(book.title, fontWeight = FontWeight.Bold)
                                Text("${book.author} · ${book.isbn}", style = MaterialTheme.typography.bodySmall)
                                Text("${book.availableCopies}/${book.totalCopies} copies available", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                                if (book.archived) Text("Archived · unavailable for new issues", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                Text("Tap details to edit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { vm.archiveBook(book.id, !book.archived) }) { Text(if (book.archived) "Restore" else "Archive") }
                        }
                    }
                }
            }
        }
    }
    if (adding) BookDialog(null) { adding = false; if (it != null) vm.saveBook(it) }
    dialog?.let { current -> BookDialog(current) { result -> dialog = null; if (result != null) vm.saveBook(result) } }
}

@Composable
private fun EmptyTableState(message: String) {
    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BookDialog(existing: BookRow?, onClose: (Book?) -> Unit) {
    var isbn by remember(existing) { mutableStateOf(existing?.isbn ?: "") }
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var author by remember(existing) { mutableStateOf(existing?.author ?: "") }
    var publisher by remember(existing) { mutableStateOf(existing?.publisher ?: "") }
    var category by remember(existing) { mutableStateOf(existing?.category ?: "") }
    var shelf by remember(existing) { mutableStateOf(existing?.shelf ?: "") }
    var copies by remember(existing) { mutableStateOf(existing?.totalCopies?.toString() ?: "1") }
    AlertDialog(onDismissRequest = { onClose(null) }, title = { Text(if (existing == null) "Add book" else "Edit book") }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(isbn, { isbn = it }, label = { Text("ISBN") }, singleLine = true)
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
            OutlinedTextField(author, { author = it }, label = { Text("Author") }, singleLine = true)
            OutlinedTextField(publisher, { publisher = it }, label = { Text("Publisher") }, singleLine = true)
            OutlinedTextField(category, { category = it }, label = { Text("Category") }, singleLine = true)
            OutlinedTextField(shelf, { shelf = it }, label = { Text("Shelf") }, singleLine = true)
            OutlinedTextField(copies, { copies = it.filter(Char::isDigit).take(6) }, label = { Text("Copies") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        }
    }, confirmButton = {
        TextButton(onClick = { onClose(Book(existing?.id ?: 0L, isbn, title, author, publisher, category, shelf, copies.toIntOrNull() ?: 0)) }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = { onClose(null) }) { Text("Cancel") } })
}

@Composable
fun MembersScreen(vm: OrreryViewModel) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MemberRow?>(null) }
    var archiveTarget by remember { mutableStateOf<MemberRow?>(null) }
    val members by vm.members.collectAsState()
    val query by vm.memberSearchQuery.collectAsState()
    val includeInactive by vm.includeInactiveMembers.collectAsState()
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    Column(Modifier.fillMaxSize().padding(if (wide) 20.dp else 16.dp)) {
        Text("Students", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Student register · class and section are required before borrowing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(value = query, onValueChange = vm::setMemberSearchQuery, label = { Text("Search student ID, name, class or section") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }, modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = { adding = true }, shape = ActionPillShape) { Icon(Icons.Default.PersonAdd, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Register student") }
            FilterChip(selected = includeInactive, onClick = { vm.setIncludeInactiveMembers(!includeInactive) }, label = { Text("Include archived") })
        }
        if (wide) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("STUDENT ID", Modifier.weight(1.0f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("STUDENT NAME", Modifier.weight(1.5f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("CLASS", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("SECTION", Modifier.weight(0.55f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("EMAIL", Modifier.weight(1.55f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("PHONE", Modifier.weight(0.9f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("OPEN LOANS", Modifier.weight(0.75f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("STATUS", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(74.dp))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                items(members, key = { it.id }) { member ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { editing = member }
                            .padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(member.memberCode, Modifier.weight(1.0f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.secondary, maxLines = 1)
                        Text(member.fullName, Modifier.weight(1.5f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(member.className, Modifier.weight(0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Text(member.section, Modifier.weight(0.55f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 1)
                        Text(member.email.ifBlank { "—" }, Modifier.weight(1.55f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(member.phone.ifBlank { "—" }, Modifier.weight(0.9f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Text(member.activeLoans.toString(), Modifier.weight(0.75f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 1)
                        Text(if (member.active) "ACTIVE" else "INACTIVE", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = if (member.active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error, maxLines = 1)
                        TextButton(
                            modifier = Modifier.semantics { contentDescription = "Edit student ${member.fullName}" },
                            onClick = { editing = member }
                        ) { Text("Edit") }
                        TextButton(modifier = Modifier.semantics { contentDescription = if (member.active) "Archive ${member.fullName}" else "Restore ${member.fullName}" }, enabled = !member.active || member.activeLoans == 0, onClick = { archiveTarget = member }) {
                            Text(if (member.active) "Archive" else "Restore")
                        }
                    }
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                }
                if (members.isEmpty()) item { EmptyTableState("No students match this search") }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                items(members, key = { it.id }) { member ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(
                                Modifier.weight(1f).clickable { editing = member },
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(member.fullName, fontWeight = FontWeight.Bold)
                                Text("${member.className} · Section ${member.section}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                Text("${member.memberCode} · ${member.activeLoans} active loan(s)", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                if (!member.active) Text("Archived · cannot borrow", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                Text("Tap details or Edit to update", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.End) {
                                TextButton(
                                    modifier = Modifier.semantics { contentDescription = "Edit student ${member.fullName}" },
                                    onClick = { editing = member }
                                ) { Text("Edit") }
                                TextButton(modifier = Modifier.semantics { contentDescription = if (member.active) "Archive ${member.fullName}" else "Restore ${member.fullName}" }, enabled = !member.active || member.activeLoans == 0, onClick = { archiveTarget = member }) {
                                    Text(if (member.active) "Archive" else "Restore")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (adding) MemberDialog(existing = null) { adding = false; if (it != null) vm.saveMember(it) }
    editing?.let { student -> MemberDialog(existing = student) { result -> editing = null; if (result != null) vm.saveMember(result) } }
    archiveTarget?.let { student ->
        AlertDialog(onDismissRequest = { archiveTarget = null },
            title = { Text(if (student.active) "Archive student?" else "Restore student?") },
            text = { Text(if (student.active) "This stops new book issues. Borrowing history remains available." else "This makes the student eligible for new issues again.") },
            confirmButton = {
                TextButton(onClick = { vm.setMemberActive(student.id, !student.active); archiveTarget = null }) {
                    Text(if (student.active) "Archive student" else "Restore student")
                }
            },
            dismissButton = { TextButton(onClick = { archiveTarget = null }) { Text("Cancel") } })
    }
}

@Composable
private fun MemberDialog(existing: MemberRow?, onClose: (Member?) -> Unit) {
    var code by remember(existing) { mutableStateOf(existing?.memberCode ?: "") }
    var name by remember(existing) { mutableStateOf(existing?.fullName ?: "") }
    var className by remember(existing) { mutableStateOf(existing?.className ?: "") }
    var section by remember(existing) { mutableStateOf(existing?.section ?: "") }
    var email by remember(existing) { mutableStateOf(existing?.email ?: "") }
    var phone by remember(existing) { mutableStateOf(existing?.phone ?: "") }
    var details by remember(existing) { mutableStateOf(existing?.studentDetails ?: "") }
    AlertDialog(onDismissRequest = { onClose(null) }, title = { Text(if (existing == null) "Register student" else "Edit student") }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(code, { if (it.length <= 40) code = it }, label = { Text("Student ID / Admission number") }, singleLine = true)
            OutlinedTextField(name, { if (it.length <= 120) name = it }, label = { Text("Student full name") }, singleLine = true)
            OutlinedTextField(
                className,
                { if (it.length <= 40) className = it },
                modifier = Modifier.testTag("student-class-input"),
                label = { Text("Class (e.g. Class 8, Nursery)") },
                singleLine = true
            )
            OutlinedTextField(
                section,
                { if (it.length <= 40) section = it },
                modifier = Modifier.testTag("student-section-input"),
                label = { Text("Section (e.g. A, B)") },
                singleLine = true
            )
            OutlinedTextField(email, { if (it.length <= 254) email = it }, label = { Text("Email (optional)") }, singleLine = true)
            OutlinedTextField(phone, { if (it.length <= 40) phone = it }, label = { Text("Phone (optional)") }, singleLine = true)
            OutlinedTextField(details, { if (it.length <= 500) details = it }, label = { Text("Other student details (optional)") })
        }
    }, confirmButton = {
        TextButton(onClick = {
            onClose(Member(id = existing?.id ?: 0L, memberCode = code, fullName = name, email = email, phone = phone,
                studentDetails = details, className = className, section = section, active = existing?.active ?: true))
        }) { Text(if (existing == null) "Save student" else "Save changes") }
    }, dismissButton = { TextButton(onClick = { onClose(null) }) { Text("Cancel") } })
}

@Composable
fun LoansScreen(vm: OrreryViewModel) {
    var issueDialog by remember { mutableStateOf(false) }
    var fineTarget by remember { mutableStateOf<LoanRow?>(null) }
    val loans by vm.loans.collectAsState()
    val allLoans by vm.reportLoans.collectAsState()
    val query by vm.loanSearchQuery.collectAsState()
    var filter by remember { mutableStateOf("All") }
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    val today = remember { LocalDate.now().toString() }
    val isOverdue: (LoanRow) -> Boolean = { loan ->
        loan.returnedOn == null && runCatching { LocalDate.parse(loan.dueOn).isBefore(LocalDate.parse(today)) }.getOrDefault(false)
    }
    val active = allLoans.filter { it.returnedOn == null }
    val overdue = active.filter(isOverdue)
    val totalFine = allLoans.sumOf { if (it.returnedOn == null) it.outstandingFinePaise else it.finePaise }
    val visibleLoans = remember(loans, filter, today) {
        when (filter) {
            "On loan" -> loans.filter { it.returnedOn == null && !isOverdue(it) }
            "Overdue" -> loans.filter(isOverdue)
            "Returned" -> loans.filter { it.returnedOn != null }
            else -> loans
        }
    }
    Column(Modifier.fillMaxSize().padding(if (wide) 20.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Circulation", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Issue, renew and return books with automatic due dates and fines", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryChip("${active.size} On loan", MaterialTheme.colorScheme.secondary)
                SummaryChip("${overdue.size} Overdue", MaterialTheme.colorScheme.error)
                SummaryChip(String.format(java.util.Locale.ROOT, "₹%.2f Fines", totalFine / 100.0), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(query, onValueChange = vm::setLoanSearchQuery, label = { Text("Search title, student, ID or class…") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.weight(1f), singleLine = true)
            Button(onClick = { issueDialog = true }, shape = ActionPillShape) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Issue a book") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("All", "On loan", "Overdue", "Returned").forEach { state ->
                FilterChip(selected = filter == state, onClick = { filter = state }, label = { Text(state) })
            }
        }
        if (wide) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("LOAN", Modifier.weight(0.45f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("TITLE", Modifier.weight(1.35f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("STUDENT", Modifier.weight(1.1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("CLASS", Modifier.weight(0.75f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("ISSUED", Modifier.weight(0.78f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("DUE", Modifier.weight(0.78f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("RETURNED", Modifier.weight(0.78f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("FINE", Modifier.weight(0.72f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("STATE", Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(126.dp))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                items(visibleLoans, key = { it.id }) { loan ->
                    val isOverdue = isOverdue(loan)
                    val shownFine = if (loan.returnedOn == null) loan.outstandingFinePaise else loan.finePaise
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 9.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("#${loan.id}", Modifier.weight(0.45f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(loan.bookTitle, Modifier.weight(1.35f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(loan.memberName, Modifier.weight(1.1f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${loan.className} · ${loan.section}", Modifier.weight(0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(loan.issuedOn, Modifier.weight(0.78f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, maxLines = 1)
                        Text(loan.dueOn, Modifier.weight(0.78f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace,
                            color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Text(loan.returnedOn ?: "—", Modifier.weight(0.78f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Text(String.format(java.util.Locale.ROOT, "₹%.2f", shownFine / 100.0), Modifier.weight(0.72f), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace,
                            color = if (isOverdue || shownFine > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        Text(when { loan.returnedOn != null -> "RETURNED"; isOverdue -> "OVERDUE"; else -> "ON LOAN" },
                            Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall,
                            color = when { loan.returnedOn != null -> MaterialTheme.colorScheme.tertiary; isOverdue -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.secondary }, maxLines = 1)
                        if (loan.returnedOn == null) {
                            Column(Modifier.width(126.dp), horizontalAlignment = Alignment.End) {
                                Row {
                                    TextButton(modifier = Modifier.semantics { contentDescription = "Return ${loan.bookTitle}" }, onClick = { vm.returnLoan(loan.id) }) { Text("Return") }
                                    TextButton(onClick = { vm.renewLoan(loan.id) }) { Text("Renew") }
                                }
                            }
                        } else if (loan.outstandingFinePaise > 0) {
                            TextButton(modifier = Modifier.semantics { contentDescription = "Settle fine ${loan.bookTitle}" }, onClick = { fineTarget = loan }) { Text("Settle fine") }
                        } else {
                            Spacer(Modifier.width(126.dp))
                        }
                    }
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                }
                if (loans.isEmpty()) item { EmptyTableState("No circulation records match this view") }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visibleLoans, key = { it.id }) { loan ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(loan.bookTitle, fontWeight = FontWeight.Bold)
                            Text(loan.memberName, style = MaterialTheme.typography.bodyMedium)
                            Text("${loan.className} · Section ${loan.section}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            Text("Due ${loan.dueOn}", style = MaterialTheme.typography.bodySmall)
                            val isOverdue = isOverdue(loan)
                            val shownFine = if (loan.returnedOn == null) loan.outstandingFinePaise else loan.finePaise
                            if (shownFine > 0) Text(
                                "${if (loan.returnedOn == null) "Accrued fine" else "Fine"} · ${String.format(java.util.Locale.ROOT, "₹%.2f", shownFine / 100.0)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isOverdue) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            )
                            Text(when { loan.returnedOn != null -> "RETURNED"; isOverdue -> "OVERDUE"; else -> "ON LOAN" },
                                style = MaterialTheme.typography.labelSmall,
                                color = when { loan.returnedOn != null -> MaterialTheme.colorScheme.tertiary; isOverdue -> MaterialTheme.colorScheme.secondary; else -> MaterialTheme.colorScheme.primary })
                            if (loan.returnedOn == null) Row {
                                TextButton(modifier = Modifier.semantics { contentDescription = "Return ${loan.bookTitle}" }, onClick = { vm.returnLoan(loan.id) }) { Text("Return") }
                                TextButton(onClick = { vm.renewLoan(loan.id) }) { Text("Renew") }
                            }
                            if (loan.returnedOn != null && loan.outstandingFinePaise > 0) TextButton(modifier = Modifier.semantics { contentDescription = "Settle fine ${loan.bookTitle}" }, onClick = { fineTarget = loan }) { Text("Settle fine") }
                        }
                    }
                }
            }
        }
    }
    if (issueDialog) IssueDialog(vm, onClose = { issueDialog = false })
    fineTarget?.let { loan ->
        FinePaymentDialog(loan, onDismiss = { fineTarget = null }, onRecord = { amount, note ->
            vm.payFine(loan.id, amount, note); fineTarget = null
        })
    }
}

@Composable
private fun SummaryChip(text: String, color: androidx.compose.ui.graphics.Color) {
    Surface(color = color.copy(alpha = 0.13f), shape = RoundedCornerShape(999.dp)) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall, color = color)
    }
}


@Composable
private fun FinePaymentDialog(
    loan: LoanRow,
    onDismiss: () -> Unit,
    onRecord: (amount: String, note: String) -> Unit
) {
    var amount by remember(loan.id) {
        mutableStateOf(String.format(java.util.Locale.ROOT, "%.2f", loan.outstandingFinePaise / 100.0))
    }
    var note by remember(loan.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settle fine") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Outstanding balance · ${String.format(java.util.Locale.ROOT, "₹%.2f", loan.outstandingFinePaise / 100.0)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) },
                    label = { Text("Payment amount (INR)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(160) },
                    label = { Text("Note (optional)") },
                    minLines = 2,
                    maxLines = 3
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onRecord(amount, note) }) { Text("Record payment") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun IssueDialog(vm: OrreryViewModel, onClose: () -> Unit) {
    val books by vm.issueBooks.collectAsState()
    val members by vm.issueMembers.collectAsState()
    var selectedBook by remember { mutableStateOf<BookRow?>(null) }
    var selectedMember by remember { mutableStateOf<MemberRow?>(null) }
    var booksExpanded by remember { mutableStateOf(false) }
    var membersExpanded by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose, title = { Text("Issue book") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box {
                OutlinedButton(onClick = { booksExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selectedBook?.let { "${it.title} · ${it.availableCopies} available" } ?: "Select an available book")
                }
                DropdownMenu(expanded = booksExpanded, onDismissRequest = { booksExpanded = false }) {
                    books.filter { !it.archived && it.availableCopies > 0 }.forEach { book ->
                        DropdownMenuItem(
                            text = { Text("${book.title} · ${book.availableCopies} available") },
                            onClick = { selectedBook = book; booksExpanded = false }
                        )
                    }
                }
            }
            Box {
                OutlinedButton(onClick = { membersExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selectedMember?.let { "${it.fullName} · ${it.className} / ${it.section}" } ?: "Select a student with class and section")
                }
                DropdownMenu(expanded = membersExpanded, onDismissRequest = { membersExpanded = false }) {
                    members.filter { it.active && it.className.isNotBlank() && it.section.isNotBlank() }.forEach { student ->
                        DropdownMenuItem(
                            text = { Text("${student.fullName} · ${student.className} / ${student.section}") },
                            onClick = { selectedMember = student; membersExpanded = false }
                        )
                    }
                }
            }
        }
    }, confirmButton = {
        TextButton(
            enabled = selectedBook != null && selectedMember != null,
            onClick = {
                vm.issue(selectedBook!!.id, selectedMember!!.id)
                onClose()
            }
        ) { Text("Issue") }
    }, dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}

@Composable
fun ReportsScreen(vm: OrreryViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loans by vm.reportLoans.collectAsState()
    val books by vm.reportBooks.collectAsState()
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    var reportType by remember { mutableStateOf("Inventory") }

    fun shareCsv(name: String, rows: List<List<String>>) {
        scope.launch {
            runCatching { exportCsv(context, name, ReportCsvExporter.encode(rows)) }
                .onSuccess { vm.message.value = "CSV export ready to share" }
                .onFailure { vm.message.value = it.message ?: "Unable to export CSV" }
        }
    }

    val headers = when (reportType) {
        "Circulation" -> listOf("LOAN", "TITLE", "STUDENT", "CLASS", "ISSUED", "DUE", "RETURNED", "STATE")
        "Overdue" -> listOf("LOAN", "TITLE", "STUDENT", "CLASS", "DUE", "FINE", "STATE")
        "Fines" -> listOf("LOAN", "TITLE", "STUDENT", "CLASS", "FINE", "PAID", "OUTSTANDING")
        else -> listOf("ISBN", "TITLE", "AUTHOR", "PUBLISHER", "CATEGORY", "SHELF", "COPIES", "STATE")
    }
    val reportRows: List<List<String>> = when (reportType) {
        "Circulation" -> loans.map { loan -> listOf(
            "#${loan.id}", loan.bookTitle, loan.memberName, "${loan.className} · ${loan.section}",
            loan.issuedOn, loan.dueOn, loan.returnedOn ?: "—",
            when { loan.returnedOn != null -> "RETURNED"; loan.dueOn < LocalDate.now().toString() -> "OVERDUE"; else -> "ON LOAN" }
        ) }
        "Overdue" -> loans.filter { it.returnedOn == null && it.dueOn < LocalDate.now().toString() }.map { loan -> listOf(
            "#${loan.id}", loan.bookTitle, loan.memberName, "${loan.className} · ${loan.section}",
            loan.dueOn, String.format(java.util.Locale.ROOT, "₹%.2f", loan.outstandingFinePaise / 100.0), "OVERDUE"
        ) }
        "Fines" -> loans.mapNotNull { loan ->
            val fine = if (loan.returnedOn == null) loan.outstandingFinePaise else loan.finePaise
            if (fine <= 0) null else listOf(
                "#${loan.id}", loan.bookTitle, loan.memberName, "${loan.className} · ${loan.section}",
                String.format(java.util.Locale.ROOT, "₹%.2f", fine / 100.0),
                String.format(java.util.Locale.ROOT, "₹%.2f", (loan.finePaise - loan.outstandingFinePaise).coerceAtLeast(0) / 100.0),
                String.format(java.util.Locale.ROOT, "₹%.2f", loan.outstandingFinePaise / 100.0)
            )
        }
        else -> books.map { book -> listOf(
            book.isbn, book.title, book.author, book.publisher, book.category, book.shelf,
            "${book.availableCopies} / ${book.totalCopies}", if (book.archived) "ARCHIVED" else "ACTIVE"
        ) }
    }

    val exportName = when (reportType) {
        "Circulation" -> "orrery-circulation.csv"
        "Overdue" -> "orrery-overdue.csv"
        "Fines" -> "orrery-fines.csv"
        else -> "orrery-inventory.csv"
    }
    val weights = when (reportType) {
        "Circulation" -> listOf(0.45f, 1.25f, 1.0f, 0.8f, 0.8f, 0.8f, 0.8f, 0.7f)
        "Overdue" -> listOf(0.45f, 1.35f, 1.05f, 0.8f, 0.85f, 0.8f, 0.65f)
        "Fines" -> listOf(0.45f, 1.3f, 1.0f, 0.8f, 0.75f, 0.75f, 0.85f)
        else -> listOf(1.15f, 1.8f, 1.25f, 1.25f, 0.9f, 0.65f, 0.75f, 0.7f)
    }

    if (wide) {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Operational reports", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Live operational datasets · shareable UTF-8 CSV", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(999.dp)) {
                    Text("${reportRows.size} rows", Modifier.padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Inventory", "Circulation", "Overdue", "Fines").forEach { type ->
                    FilterChip(selected = reportType == type, onClick = { reportType = type }, label = { Text(type) })
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { shareCsv(exportName, listOf(headers) + reportRows) }, shape = ActionPillShape) {
                    Icon(Icons.Default.FileDownload, contentDescription = null)
                    Spacer(Modifier.width(7.dp))
                    Text("Export CSV")
                }
            }
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                headers.forEachIndexed { index, header ->
                    Text(header, Modifier.weight(weights[index]), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                items(reportRows) { row ->
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 9.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        row.forEachIndexed { index, value ->
                            Text(value, Modifier.weight(weights[index]), style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    value == "OVERDUE" -> MaterialTheme.colorScheme.error
                                    value == "RETURNED" || value == "ACTIVE" -> MaterialTheme.colorScheme.tertiary
                                    value.startsWith("₹") -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.onSurface
                                }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                }
                if (reportRows.isEmpty()) item { EmptyTableState("No records in this report") }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Reports", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Exports include the full library, not just the current search results.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = {
                val rows = buildList {
                    add(listOf("ISBN", "Title", "Author", "Category", "Copies", "Available", "Status"))
                    books.forEach { book -> add(listOf(book.isbn, book.title, book.author, book.category, book.totalCopies.toString(), book.availableCopies.toString(), if (book.archived) "Archived" else "Active")) }
                }
                shareCsv("orrery-inventory.csv", rows)
            }, shape = ActionPillShape) { Text("Export inventory CSV") }
            Button(onClick = {
                val rows = buildList {
                    add(listOf("Book", "Student", "Class", "Section", "Student ID", "Issued", "Due", "Returned"))
                    loans.forEach { loan -> add(listOf(loan.bookTitle, loan.memberName, loan.className, loan.section, loan.memberCode, loan.issuedOn, loan.dueOn, loan.returnedOn ?: "")) }
                }
                shareCsv("orrery-circulation.csv", rows)
            }, shape = ActionPillShape) { Text("Export circulation CSV") }
            Button(onClick = {
                val rows = buildList {
                    add(listOf("Loan ID", "Title", "Student", "Class", "Section", "Fine (INR)", "Paid (INR)", "Outstanding (INR)"))
                    loans.forEach { loan ->
                        val assessedFine = if (loan.returnedOn == null) loan.outstandingFinePaise else loan.finePaise
                        if (assessedFine > 0) {
                            val paid = (loan.finePaise - loan.outstandingFinePaise).coerceAtLeast(0)
                            add(listOf(
                                loan.id.toString(), loan.bookTitle, loan.memberName, loan.className, loan.section,
                                String.format(java.util.Locale.ROOT, "%.2f", assessedFine / 100.0),
                                String.format(java.util.Locale.ROOT, "%.2f", paid / 100.0),
                                String.format(java.util.Locale.ROOT, "%.2f", loan.outstandingFinePaise / 100.0)
                            ))
                        }
                    }
                }
                shareCsv("orrery-fines.csv", rows)
            }, shape = ActionPillShape) { Text("Export fines CSV") }
        }
    }
}

private suspend fun exportCsv(context: Context, name: String, content: String) {
    val file = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        File(directory, name).apply { writeText(content, Charsets.UTF_8) }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Export $name"))
}

@Composable
fun SettingsScreen(vm: OrreryViewModel) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backupManager = remember { BackupManager(context, OrreryDatabase.get(context)) }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setNotificationsEnabled(true) else vm.message.value = "Notification permission was not granted"
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val temp = File.createTempFile("orrery-backup-", ".json", context.cacheDir)
                    try {
                        backupManager.createBackup(temp)
                        val output = context.contentResolver.openOutputStream(uri) ?: throw IllegalStateException("Unable to create the selected backup file")
                        output.use { destination -> temp.inputStream().use { source -> source.copyTo(destination) } }
                    } finally { temp.delete() }
                }
                vm.message.value = "Backup exported"
            }.onFailure { vm.message.value = it.message ?: "Unable to export backup" }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pendingRestore = uri }
    var loanDays by remember(settings) { mutableStateOf(settings["loan_days"] ?: "14") }
    var fine by remember(settings) { mutableStateOf(((settings["fine_per_day_paise"]?.toLongOrNull() ?: 500) / 100.0).toString()) }
    var renewals by remember(settings) { mutableStateOf(settings["max_renewals"] ?: "1") }
    var theme by remember(settings) { mutableStateOf(settings["theme"] ?: "dark") }
    var accent by remember(settings) { mutableStateOf(settings["accent"] ?: "crimson") }
    val notificationsEnabled = settings["notifications_enabled"] == "true"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("System", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        OutlinedTextField(loanDays, { loanDays = it.filter(Char::isDigit).take(3) }, label = { Text("Loan period (days)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        OutlinedTextField(fine, { fine = it.filter { ch -> ch.isDigit() || ch == '.' }.take(8) }, label = { Text("Daily fine (INR)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
        OutlinedTextField(renewals, { renewals = it.filter(Char::isDigit).take(2) }, label = { Text("Renewal limit") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
        Text("Appearance", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(theme == "system", { theme = "system" }, label = { Text("System") })
            FilterChip(theme == "dark", { theme = "dark" }, label = { Text("Dark") })
            FilterChip(theme == "light", { theme = "light" }, label = { Text("Light") })
        }
        Text("Accent colour", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FilterChip(accent == "crimson", { accent = "crimson" }, label = { Text("Crimson") })
            FilterChip(accent == "teal", { accent = "teal" }, label = { Text("Teal") })
            FilterChip(accent == "cyan", { accent = "cyan" }, label = { Text("Cyan") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FilterChip(accent == "amber", { accent = "amber" }, label = { Text("Amber") })
            FilterChip(accent == "rose", { accent = "rose" }, label = { Text("Rose") })
        }
        Button(onClick = {
            val days = loanDays.toIntOrNull()
            val renewalLimit = renewals.toIntOrNull()
            when {
                days == null -> vm.message.value = "Enter a whole number for the loan period"
                renewalLimit == null -> vm.message.value = "Enter a whole number for the renewal limit"
                else -> vm.saveSettings(days, fine, renewalLimit, theme, accent)
            }
        }, shape = ActionPillShape) { Text("Save settings") }
        HorizontalDivider()
        Text("Reminders", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Daily loan alerts", fontWeight = FontWeight.Medium)
                Text("Checks overdue and next-3-day loans on this device. No network required.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = notificationsEnabled, onCheckedChange = { enabled ->
                if (!enabled) vm.setNotificationsEnabled(false)
                else if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else vm.setNotificationsEnabled(true)
            })
        }
        HorizontalDivider()
        Text("Data safety", style = MaterialTheme.typography.titleMedium)
        Text("Exported backups contain student and circulation details. Store them in a private location.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { exportLauncher.launch("orrery-backup-v1.json") }) { Text("Export JSON backup") }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }) { Text("Restore backup") }
        }
    }
    if (pendingRestore != null) {
        val uri = pendingRestore
        AlertDialog(onDismissRequest = { pendingRestore = null }, title = { Text("Restore backup?") },
            text = { Text("This replaces the current ORRERY library data. Continue only if you have a current backup.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { backupManager.restore(uri!!) } }
                            .onSuccess { vm.message.value = "Backup restored"; vm.refreshDashboard(); vm.refreshSettings() }
                            .onFailure { vm.message.value = it.message ?: "Unable to restore backup" }
                    }
                }) { Text("Replace data") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } })
    }
}
