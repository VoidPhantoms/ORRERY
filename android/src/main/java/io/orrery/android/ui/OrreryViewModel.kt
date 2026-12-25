package io.orrery.android.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.orrery.android.data.*
import io.orrery.android.data.entity.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class OrreryViewModel(private val repository: LibraryRepository) : ViewModel() {
    private val bookQuery = MutableStateFlow("")
    private val memberQuery = MutableStateFlow("")
    private val loanQuery = MutableStateFlow("")
    private val archivedBooks = MutableStateFlow(false)
    private val inactiveMembers = MutableStateFlow(false)

    val bookSearchQuery = bookQuery.asStateFlow()
    val memberSearchQuery = memberQuery.asStateFlow()
    val loanSearchQuery = loanQuery.asStateFlow()
    val includeArchivedBooks = archivedBooks.asStateFlow()
    val includeInactiveMembers = inactiveMembers.asStateFlow()

    val books = combine(bookQuery, archivedBooks) { q, archived -> q to archived }
        .flatMapLatest { (q, archived) -> repository.books(q, includeArchived = archived) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val members = combine(memberQuery, inactiveMembers) { q, inactive -> q to inactive }
        .flatMapLatest { (q, inactive) -> repository.members(q, includeInactive = inactive) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val loans = loanQuery.flatMapLatest { repository.loans("All", it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Pickers and reports use full datasets, not the active screen's search/filter.
    val issueBooks = repository.books().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val issueMembers = repository.members().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reportBooks = repository.books(includeArchived = true).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val reportLoans = repository.loans("All", "").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val activityLoans = reportLoans
    val categories = repository.categories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val message = MutableStateFlow("")
    val dashboard = MutableStateFlow<Dashboard?>(null)
    val settings = MutableStateFlow<Map<String, String>>(emptyMap())

    init { refreshDashboard(); refreshSettings() }
    fun setBookSearchQuery(value: String) { bookQuery.value = value }
    fun setMemberSearchQuery(value: String) { memberQuery.value = value }
    fun setLoanSearchQuery(value: String) { loanQuery.value = value }
    fun setIncludeArchivedBooks(value: Boolean) { archivedBooks.value = value }
    fun setIncludeInactiveMembers(value: Boolean) { inactiveMembers.value = value }

    fun refreshDashboard() = viewModelScope.launch {
        runCatching { dashboard.value = repository.dashboard() }.onFailure { message.value = it.message ?: "Unable to load dashboard" }
    }
    fun refreshSettings() = viewModelScope.launch {
        runCatching { settings.value = repository.settings() }.onFailure { message.value = it.message ?: "Unable to load settings" }
    }
    fun saveBook(book: Book) = viewModelScope.launch {
        runCatching { repository.saveBook(book); message.value = "Book saved"; refreshDashboard() }
            .onFailure { message.value = it.message ?: "Unable to save book" }
    }
    fun archiveBook(id: Long, archived: Boolean) = viewModelScope.launch {
        runCatching {
            repository.archiveBook(id, archived); message.value = if (archived) "Book archived" else "Book restored"; refreshDashboard()
        }.onFailure { message.value = it.message ?: "Unable to update book" }
    }
    fun deleteBook(id: Long) = viewModelScope.launch {
        runCatching { repository.deleteBook(id); message.value = "Book removed"; refreshDashboard() }
            .onFailure { message.value = it.message ?: "Unable to remove book" }
    }
    fun saveMember(member: Member) = viewModelScope.launch {
        runCatching { repository.saveMember(member); message.value = "Student saved" }
            .onFailure { message.value = it.message ?: "Unable to save student" }
    }
    fun setMemberActive(id: Long, active: Boolean) = viewModelScope.launch {
        runCatching {
            repository.setMemberActive(id, active); message.value = if (active) "Student restored" else "Student archived"; refreshDashboard()
        }.onFailure { message.value = it.message ?: "Unable to update student" }
    }
    fun deleteMember(id: Long) = viewModelScope.launch {
        runCatching { repository.deleteMember(id); message.value = "Student removed" }
            .onFailure { message.value = it.message ?: "Unable to remove student" }
    }
    fun issue(bookId: Long, memberId: Long) = viewModelScope.launch {
        runCatching { repository.issue(bookId, memberId); message.value = "Book issued"; refreshDashboard() }
            .onFailure { message.value = it.message ?: "Unable to issue book" }
    }
    fun returnLoan(id: Long) = viewModelScope.launch {
        runCatching { repository.returnLoan(id); message.value = "Book returned"; refreshDashboard() }
            .onFailure { message.value = it.message ?: "Unable to return book" }
    }
    fun renewLoan(id: Long) = viewModelScope.launch {
        runCatching { repository.renewLoan(id); message.value = "Loan renewed"; refreshDashboard() }
            .onFailure { message.value = it.message ?: "Unable to renew loan" }
    }
    fun payFine(id: Long, rupees: String, note: String) = viewModelScope.launch {
        runCatching {
            val paise = (rupees.toBigDecimalOrNull()?.multiply(java.math.BigDecimal("100"))?.setScale(0)?.longValueExact()
                ?: throw IllegalArgumentException("Enter a valid payment"))
            repository.payFine(id, paise, note); message.value = "Payment recorded"; refreshDashboard()
        }.onFailure { message.value = it.message ?: "Unable to record payment" }
    }
    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch {
        runCatching {
            repository.saveNotificationsEnabled(enabled); refreshSettings()
            message.value = if (enabled) "Daily offline reminders enabled" else "Reminders disabled"
        }.onFailure { message.value = it.message ?: "Unable to update reminders" }
    }
    fun saveSettings(loanDays: Int, fineRupees: String, renewals: Int, theme: String, accent: String) = viewModelScope.launch {
        runCatching {
            val paise = (fineRupees.toBigDecimalOrNull()?.multiply(java.math.BigDecimal("100"))?.setScale(0)?.longValueExact()
                ?: throw IllegalArgumentException("Enter a valid fine rate"))
            repository.saveSettings(loanDays, paise, renewals, theme, accent); refreshSettings(); message.value = "Settings saved"
        }.onFailure { message.value = it.message ?: "Unable to save settings" }
    }
}
