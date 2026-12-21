package io.orrery.android

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.orrery.android.data.entity.*
import io.orrery.android.data.BackupManager
import io.orrery.android.data.OrreryDatabase
import io.orrery.android.ui.OrreryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun DashboardScreen(vm: OrreryViewModel) {
    val stats by vm.dashboard.collectAsState()
    LaunchedEffect(Unit) { vm.refreshDashboard() }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Intelligence dashboard", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Titles", stats?.titleCount?.toString() ?: "—", Modifier.weight(1f))
                StatCard("Available", stats?.availableCopies?.toString() ?: "—", Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Borrowers", stats?.activeBorrowers?.toString() ?: "—", Modifier.weight(1f))
                StatCard("Overdue", stats?.overdueLoans?.toString() ?: "—", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) { Text(label, style = MaterialTheme.typography.labelLarge); Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun BooksScreen(vm: OrreryViewModel) {
    var dialog by remember { mutableStateOf<BookRow?>(null) }
    var adding by remember { mutableStateOf(false) }
    val books by vm.books.collectAsState()
    val query by vm.searchQuery.collectAsState()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(value = query, onValueChange = vm::setQuery, label = { Text("Search catalogue") }, leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { adding = true }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Add book") }
            var archived by remember { mutableStateOf(false) }
            FilterChip(selected = archived, onClick = { archived = !archived; vm.setIncludeArchived(archived) }, label = { Text("Include archived") })
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(books) { book ->
                Card(onClick = { dialog = book }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) { Text(book.title, fontWeight = FontWeight.Bold); Text("${book.author} · ${book.isbn}", style = MaterialTheme.typography.bodySmall) }
                        Text("${book.availableCopies}/${book.totalCopies}")
                    }
                }
            }
        }
    }
    if (adding) BookDialog(null) { adding = false; if (it != null) vm.saveBook(it) }
    dialog?.let { editingBook ->
        BookDialog(editingBook) { result ->
            dialog = null
            if (result != null) vm.saveBook(result)
        }
    }
}

@Composable
private fun BookDialog(existing: BookRow?, onClose: (Book?) -> Unit) {
    var id by remember(existing) { mutableStateOf(existing?.id ?: 0L) }
    var isbn by remember(existing) { mutableStateOf(existing?.isbn ?: "") }
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var author by remember(existing) { mutableStateOf(existing?.author ?: "") }
    var publisher by remember(existing) { mutableStateOf(existing?.publisher ?: "") }
    var category by remember(existing) { mutableStateOf(existing?.category ?: "") }
    var shelf by remember(existing) { mutableStateOf(existing?.shelf ?: "") }
    var copies by remember(existing) { mutableStateOf(existing?.totalCopies?.toString() ?: "1") }
    AlertDialog(
        onDismissRequest = { onClose(null) },
        title = { Text(if (id == 0L) "Add book" else "Edit book") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(isbn, { isbn = it }, label = { Text("ISBN") })
                OutlinedTextField(title, { title = it }, label = { Text("Title") })
                OutlinedTextField(author, { author = it }, label = { Text("Author") })
                OutlinedTextField(publisher, { publisher = it }, label = { Text("Publisher") })
                OutlinedTextField(category, { category = it }, label = { Text("Category") })
                OutlinedTextField(shelf, { shelf = it }, label = { Text("Shelf") })
                OutlinedTextField(copies, { copies = it }, label = { Text("Copies") })
            }
        },
        confirmButton = { TextButton(onClick = { onClose(Book(id, isbn, title, author, publisher, category, shelf, copies.toIntOrNull() ?: 0)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { onClose(null) }) { Text("Cancel") } }
    )
}

@Composable
fun MembersScreen(vm: OrreryViewModel) {
    var adding by remember { mutableStateOf(false) }
    val members by vm.members.collectAsState()
    val query by vm.searchQuery.collectAsState()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(query, onValueChange = vm::setQuery, label = { Text("Search members") }, leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { adding = true }, modifier = Modifier.padding(vertical = 8.dp)) { Icon(Icons.Default.PersonAdd, null); Spacer(Modifier.width(8.dp)); Text("Register member") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(members) { member -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text(member.fullName, fontWeight = FontWeight.Bold); Text("${member.memberCode} · ${member.activeLoans} active loan(s)") } } }
        }
    }
    if (adding) MemberDialog { adding = false; if (it != null) vm.saveMember(it) }
}

@Composable
private fun MemberDialog(onClose: (Member?) -> Unit) {
    var code by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var email by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }; var details by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { onClose(null) }, title = { Text("Register member") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(code, { code = it }, label = { Text("Member ID") })
            OutlinedTextField(name, { name = it }, label = { Text("Full name") })
            OutlinedTextField(email, { email = it }, label = { Text("Email") })
            OutlinedTextField(phone, { phone = it }, label = { Text("Phone") })
            OutlinedTextField(details, { details = it }, label = { Text("Student details") })
        }
    }, confirmButton = { TextButton(onClick = { onClose(Member(memberCode = code, fullName = name, email = email, phone = phone, studentDetails = details)) }) { Text("Save") } }, dismissButton = { TextButton(onClick = { onClose(null) }) { Text("Cancel") } })
}

@Composable
fun LoansScreen(vm: OrreryViewModel) {
    var issueDialog by remember { mutableStateOf(false) }
    val loans by vm.loans.collectAsState()
    val query by vm.searchQuery.collectAsState()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(query, onValueChange = vm::setQuery, label = { Text("Search circulation") }, leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { issueDialog = true }, modifier = Modifier.padding(vertical = 8.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Issue book") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(loans) { loan ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(loan.bookTitle, fontWeight = FontWeight.Bold)
                        Text("${loan.memberName} · Due ${loan.dueOn}", style = MaterialTheme.typography.bodySmall)
                        if (loan.returnedOn == null) Row {
                            TextButton(onClick = { vm.returnLoan(loan.id) }) { Text("Return") }
                            TextButton(onClick = { vm.renewLoan(loan.id) }) { Text("Renew") }
                        }
                    }
                }
            }
        }
    }
    if (issueDialog) {
        LaunchedEffect(Unit) { vm.setQuery("") }
        IssueDialog(vm, onClose = { issueDialog = false })
    }
}

@Composable
private fun IssueDialog(vm: OrreryViewModel, onClose: () -> Unit) {
    val books by vm.books.collectAsState()
    val members by vm.members.collectAsState()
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
                    Text(selectedMember?.let { "${it.fullName} · ${it.memberCode}" } ?: "Select an active member")
                }
                DropdownMenu(expanded = membersExpanded, onDismissRequest = { membersExpanded = false }) {
                    members.filter { it.active }.forEach { member ->
                        DropdownMenuItem(
                            text = { Text("${member.fullName} · ${member.memberCode}") },
                            onClick = { selectedMember = member; membersExpanded = false }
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
    val loans by vm.loans.collectAsState()
    val books by vm.books.collectAsState()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Reports", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Button(onClick = { exportCsv(context, "orrery-inventory.csv", "ISBN,Title,Author,Category,Copies,Available\n" + books.joinToString("\n") { "\"${it.isbn}\",\"${it.title}\",\"${it.author}\",\"${it.category}\",${it.totalCopies},${it.availableCopies}" }) }) { Text("Export inventory CSV") }
        Button(onClick = { exportCsv(context, "orrery-circulation.csv", "Book,Member,Issued,Due,Returned\n" + loans.joinToString("\n") { "\"${it.bookTitle}\",\"${it.memberName}\",${it.issuedOn},${it.dueOn},${it.returnedOn ?: ""}" }) }) { Text("Export circulation CSV") }
    }
}

private fun exportCsv(context: Context, name: String, content: String) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val file = File(dir, name)
    file.writeText(content)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply { type = "text/csv"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    context.startActivity(Intent.createChooser(intent, "Export $name"))
}

@Composable
fun SettingsScreen(vm: OrreryViewModel) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backupManager = remember { BackupManager(context, OrreryDatabase.get(context)) }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val temp = File(context.cacheDir, "orrery-backup.json")
                        backupManager.createBackup(temp)
                        context.contentResolver.openOutputStream(uri)?.use { it.write(temp.readBytes()) }
                            ?: throw IllegalStateException("Unable to create the selected backup file")
                    }
                    vm.message.value = "Backup exported"
                }.onFailure { vm.message.value = it.message ?: "Unable to export backup" }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingRestore = uri
    }
    var loanDays by remember(settings) { mutableStateOf(settings["loan_days"] ?: "14") }
    var fine by remember(settings) { mutableStateOf(((settings["fine_per_day_paise"]?.toLongOrNull() ?: 500) / 100.0).toString()) }
    var renewals by remember(settings) { mutableStateOf(settings["max_renewals"] ?: "1") }
    var theme by remember(settings) { mutableStateOf(settings["theme"] ?: "dark") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("System", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        OutlinedTextField(loanDays, { loanDays = it }, label = { Text("Loan period (days)") })
        OutlinedTextField(fine, { fine = it }, label = { Text("Daily fine (INR)") })
        OutlinedTextField(renewals, { renewals = it }, label = { Text("Renewal limit") })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(theme == "dark", { theme = "dark" }, label = { Text("Dark") }); FilterChip(theme == "light", { theme = "light" }, label = { Text("Light") }) }
        Button(onClick = { vm.saveSettings(loanDays.toIntOrNull() ?: 14, fine, renewals.toIntOrNull() ?: 1, theme) }) { Text("Save settings") }
        HorizontalDivider()
        Text("Data safety", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { exportLauncher.launch("orrery-backup-v1.json") }) { Text("Export JSON backup") }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json")) }) { Text("Restore backup") }
        }
    }
    if (pendingRestore != null) {
        val uri = pendingRestore
        AlertDialog(onDismissRequest = { pendingRestore = null }, title = { Text("Restore backup?") },
            text = { Text("This replaces the current ORRERY library data. Continue only if you have a current backup.") },
            confirmButton = { TextButton(onClick = {
                pendingRestore = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { backupManager.restore(uri!!) } }
                        .onSuccess { vm.message.value = "Backup restored"; vm.refreshDashboard(); vm.refreshSettings() }
                        .onFailure { vm.message.value = it.message ?: "Unable to restore backup" }
                }
            }) { Text("Replace data") } },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } })
    }
}
