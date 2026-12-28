package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.BusinessCategory
import com.example.data.model.Lead
import com.example.data.model.LeadStatus
import com.example.data.model.MainDestination
import com.example.data.model.OsmBusiness
import com.example.data.model.OutreachTone
import com.example.data.model.SearchListFilter
import com.example.data.model.UiState
import com.example.data.model.WebsiteRequirements
import com.example.data.model.WebsiteThemeStyle
import com.example.data.remote.GeminiRepository
import com.example.data.remote.LeadRepository
import com.example.data.remote.OverpassRepository
import com.example.data.remote.SearchBusinessesResult
import com.example.data.util.BusinessUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(
    private val userId: String,
    private val leadRepository: LeadRepository,
    private val overpassRepository: OverpassRepository = OverpassRepository(),
    private val geminiRepository: GeminiRepository = GeminiRepository()
) : ViewModel() {

    private val _currentDestination = MutableStateFlow(MainDestination.FIND)
    val currentDestination: StateFlow<MainDestination> = _currentDestination.asStateFlow()

    private val backStack = ArrayDeque<MainDestination>()

    // Search form state (no hardcoded fake business results!)
    private val _cityInput = MutableStateFlow("")
    val cityInput: StateFlow<String> = _cityInput.asStateFlow()

    private val _selectedCategory = MutableStateFlow(BusinessCategory.CAFES_BAKERIES)
    val selectedCategory: StateFlow<BusinessCategory> = _selectedCategory.asStateFlow()

    private val _radiusMeters = MutableStateFlow(5000)
    val radiusMeters: StateFlow<Int> = _radiusMeters.asStateFlow()

    private val _searchState = MutableStateFlow<UiState<SearchBusinessesResult>>(UiState.Idle)
    val searchState: StateFlow<UiState<SearchBusinessesResult>> = _searchState.asStateFlow()

    private val _listFilter = MutableStateFlow(SearchListFilter.ALL)
    val listFilter: StateFlow<SearchListFilter> = _listFilter.asStateFlow()

    private val _savedFilter = MutableStateFlow<LeadStatus?>(null)
    val savedFilter: StateFlow<LeadStatus?> = _savedFilter.asStateFlow()

    // Active business for Write Message / Build Website
    private val _selectedBusiness = MutableStateFlow<OsmBusiness?>(null)
    val selectedBusiness: StateFlow<OsmBusiness?> = _selectedBusiness.asStateFlow()

    private val _outreachMessage = MutableStateFlow("")
    val outreachMessage: StateFlow<String> = _outreachMessage.asStateFlow()

    private val _outreachTone = MutableStateFlow(OutreachTone.HONEST_FRIENDLY)
    val outreachTone: StateFlow<OutreachTone> = _outreachTone.asStateFlow()

    private val _messageGenState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val messageGenState: StateFlow<UiState<String>> = _messageGenState.asStateFlow()

    // Website Builder state
    private val _websiteRequirements = MutableStateFlow(WebsiteRequirements())
    val websiteRequirements: StateFlow<WebsiteRequirements> = _websiteRequirements.asStateFlow()

    private val _websiteGenState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val websiteGenState: StateFlow<UiState<String>> = _websiteGenState.asStateFlow()

    private val _websiteCharCount = MutableStateFlow(0)
    val websiteCharCount: StateFlow<Int> = _websiteCharCount.asStateFlow()

    private val _generatedHtmlByOsmKey = MutableStateFlow<Map<String, String>>(emptyMap())
    val generatedHtmlByOsmKey: StateFlow<Map<String, String>> = _generatedHtmlByOsmKey.asStateFlow()

    // Toast / transient feedback channel
    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private var messageGenJob: Job? = null
    private var websiteGenJob: Job? = null

    val savedLeadsState: StateFlow<UiState<List<Lead>>> = leadRepository.observeLeads(userId)
        .map<List<Lead>, UiState<List<Lead>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            emit(UiState.Error(rootError.message ?: "Failed to load saved leads."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading("Loading saved leads...")
        )

    fun savedLeadsMap(): Map<String, Lead> {
        val state = savedLeadsState.value
        return if (state is UiState.Success) {
            state.data.associateBy { it.osmKey }
        } else {
            emptyMap()
        }
    }

    fun updateCityInput(value: String) {
        _cityInput.value = value
    }

    fun updateCategory(category: BusinessCategory) {
        _selectedCategory.value = category
    }

    fun updateRadius(meters: Int) {
        _radiusMeters.value = meters
    }

    fun updateListFilter(filter: SearchListFilter) {
        _listFilter.value = filter
    }

    fun updateSavedFilter(status: LeadStatus?) {
        _savedFilter.value = status
    }

    fun updateOutreachMessage(value: String) {
        _outreachMessage.value = value.take(2000)
    }

    fun updateOutreachTone(tone: OutreachTone) {
        _outreachTone.value = tone
    }

    fun updateWebsiteTagline(value: String) {
        _websiteRequirements.value = _websiteRequirements.value.copy(tagline = value.take(240))
    }

    fun updateWebsiteServices(value: String) {
        _websiteRequirements.value = _websiteRequirements.value.copy(servicesOrMenu = value.take(600))
    }

    fun updateWebsiteExtraNotes(value: String) {
        _websiteRequirements.value = _websiteRequirements.value.copy(extraNotes = value.take(400))
    }

    fun updateWebsiteTheme(style: WebsiteThemeStyle) {
        _websiteRequirements.value = _websiteRequirements.value.copy(themeStyle = style)
    }

    fun selectTopLevelTab(destination: MainDestination) {
        if (destination == MainDestination.FIND || destination == MainDestination.SAVED) {
            backStack.clear()
            _currentDestination.value = destination
        }
    }

    private fun navigateTo(destination: MainDestination) {
        if (_currentDestination.value != destination) {
            backStack.addLast(_currentDestination.value)
            _currentDestination.value = destination
        }
    }

    fun navigateBack() {
        val previous = backStack.removeLastOrNull()
        _currentDestination.value = previous ?: MainDestination.FIND
    }

    fun searchClients() {
        val city = _cityInput.value.trim()
        if (city.length < 2) {
            _toastEvents.tryEmit("Please enter a city name first.")
            return
        }
        val category = _selectedCategory.value
        val radius = _radiusMeters.value

        navigateTo(MainDestination.RESULTS)
        _listFilter.value = SearchListFilter.ALL
        _searchState.value = UiState.Loading("Locating $city...")

        viewModelScope.launch {
            val result = overpassRepository.searchBusinessesWithoutWebsite(
                cityQuery = city,
                category = category,
                radiusMeters = radius,
                onProgress = { statusText ->
                    _searchState.value = UiState.Loading(statusText)
                }
            )
            result.fold(
                onSuccess = { data ->
                    _searchState.value = UiState.Success(data)
                },
                onFailure = { error ->
                    _searchState.value = UiState.Error(
                        error.message ?: "Failed to load businesses from OpenStreetMap."
                    )
                }
            )
        }
    }

    fun openWriteMessage(business: OsmBusiness, autoGenerateIfEmpty: Boolean = true) {
        val existing = savedLeadsMap()[business.osmKey]
        val mergedBusiness = if (existing != null && existing.phone.isNotBlank() && business.phone.isBlank()) {
            business.copy(phone = existing.phone)
        } else {
            business
        }
        _selectedBusiness.value = mergedBusiness
        _outreachMessage.value = existing?.outreachMessage.orEmpty()
        _messageGenState.value = if (_outreachMessage.value.isNotBlank()) {
            UiState.Success(_outreachMessage.value)
        } else {
            UiState.Idle
        }
        navigateTo(MainDestination.WRITE_MESSAGE)

        if (autoGenerateIfEmpty && _outreachMessage.value.isBlank()) {
            generateOutreachMessage()
        }
    }

    fun generateOutreachMessage() {
        val business = _selectedBusiness.value ?: return
        messageGenJob?.cancel()
        _messageGenState.value = UiState.Loading("Drafting honest message with Gemini...")
        messageGenJob = viewModelScope.launch {
            val result = geminiRepository.streamOutreachMessage(
                business = business,
                tone = _outreachTone.value,
                onPartialText = { partial ->
                    _outreachMessage.value = partial.take(2000)
                }
            )
            result.fold(
                onSuccess = { finalText ->
                    val trimmed = finalText.take(2000)
                    _outreachMessage.value = trimmed
                    _messageGenState.value = UiState.Success(trimmed)
                },
                onFailure = { error ->
                    _messageGenState.value = UiState.Error(
                        error.message ?: "Could not generate message with Gemini."
                    )
                }
            )
        }
    }

    fun openBuildWebsite(business: OsmBusiness? = null) {
        val target = business ?: _selectedBusiness.value ?: return
        val existing = savedLeadsMap()[target.osmKey]
        val merged = if (existing != null && existing.phone.isNotBlank() && target.phone.isBlank()) {
            target.copy(phone = existing.phone)
        } else {
            target
        }
        _selectedBusiness.value = merged
        _websiteRequirements.value = WebsiteRequirements(
            extraNotes = existing?.websiteNotes.orEmpty()
        )
        val cachedHtml = _generatedHtmlByOsmKey.value[merged.osmKey]
        _websiteGenState.value = if (!cachedHtml.isNullOrBlank()) {
            UiState.Success(cachedHtml)
        } else {
            UiState.Idle
        }
        _websiteCharCount.value = cachedHtml?.length ?: 0
        navigateTo(MainDestination.BUILD_WEBSITE)
    }

    fun generateWebsiteHtml() {
        val business = _selectedBusiness.value ?: return
        websiteGenJob?.cancel()
        _websiteCharCount.value = 0
        _websiteGenState.value = UiState.Loading("Building single-file HTML with Gemini...")
        websiteGenJob = viewModelScope.launch {
            val result = geminiRepository.streamWebsiteHtml(
                business = business,
                requirements = _websiteRequirements.value,
                onPartialLength = { count ->
                    _websiteCharCount.value = count
                }
            )
            result.fold(
                onSuccess = { html ->
                    _generatedHtmlByOsmKey.value = _generatedHtmlByOsmKey.value + (business.osmKey to html)
                    _websiteGenState.value = UiState.Success(html)
                    val notesSummary = buildString {
                        if (_websiteRequirements.value.tagline.isNotBlank()) append(_websiteRequirements.value.tagline)
                        if (_websiteRequirements.value.extraNotes.isNotBlank()) {
                            if (isNotEmpty()) append(" | ")
                            append(_websiteRequirements.value.extraNotes)
                        }
                    }.take(1000)
                    saveLead(
                        business = business,
                        websiteGenerated = true,
                        websiteNotes = notesSummary,
                        silent = true
                    )
                    _toastEvents.tryEmit("Website HTML ready to preview and download.")
                },
                onFailure = { error ->
                    _websiteGenState.value = UiState.Error(
                        error.message ?: "Failed to generate website HTML."
                    )
                }
            )
        }
    }

    fun saveLead(
        business: OsmBusiness,
        status: LeadStatus? = null,
        outreachMessage: String? = null,
        phoneOverride: String? = null,
        websiteGenerated: Boolean? = null,
        websiteNotes: String? = null,
        silent: Boolean = false
    ) {
        val existing = savedLeadsMap()[business.osmKey]
        viewModelScope.launch {
            val result = leadRepository.upsertLead(
                business = business,
                status = status,
                outreachMessage = outreachMessage,
                phoneOverride = phoneOverride,
                websiteGenerated = websiteGenerated,
                websiteNotes = websiteNotes,
                existingLead = existing
            )
            result.fold(
                onSuccess = {
                    if (!silent) _toastEvents.tryEmit("Saved ${business.name} to leads.")
                },
                onFailure = { error ->
                    _toastEvents.tryEmit(error.message ?: "Could not save lead.")
                }
            )
        }
    }

    fun saveManualPhoneForSelected(rawPhone: String) {
        val business = _selectedBusiness.value ?: return
        val sanitized = BusinessUtils.sanitizePhoneForWhatsApp(rawPhone)
        if (sanitized.isEmpty()) {
            _toastEvents.tryEmit("Enter a valid phone number with country code (7–15 digits).")
            return
        }
        val cleanedDisplay = rawPhone.trim().take(40)
        val updatedBusiness = business.copy(phone = cleanedDisplay)
        _selectedBusiness.value = updatedBusiness
        saveLead(business = updatedBusiness, phoneOverride = cleanedDisplay, silent = true)
        _toastEvents.tryEmit("Phone number saved — WhatsApp is now ready.")
    }

    fun updateStatusForLead(business: OsmBusiness, status: LeadStatus) {
        val existing = savedLeadsMap()[business.osmKey]
        viewModelScope.launch {
            val result = if (existing != null) {
                leadRepository.updateLeadStatus(business.osmKey, status)
            } else {
                leadRepository.upsertLead(
                    business = business,
                    status = status,
                    outreachMessage = if (_selectedBusiness.value?.osmKey == business.osmKey) {
                        _outreachMessage.value
                    } else {
                        null
                    }
                )
            }
            result.fold(
                onSuccess = {
                    _toastEvents.tryEmit("Marked as ${status.label}.")
                },
                onFailure = { error ->
                    _toastEvents.tryEmit(error.message ?: "Failed to update status.")
                }
            )
        }
    }

    fun markSentOnWhatsApp(business: OsmBusiness, message: String) {
        saveLead(
            business = business,
            status = LeadStatus.CONTACTED,
            outreachMessage = message,
            silent = true
        )
        _toastEvents.tryEmit("Opening WhatsApp • Marked as Contacted")
    }

    fun deleteLead(osmKey: String) {
        viewModelScope.launch {
            val result = leadRepository.deleteLead(osmKey)
            result.fold(
                onSuccess = { _toastEvents.tryEmit("Removed lead from Saved.") },
                onFailure = { error -> _toastEvents.tryEmit(error.message ?: "Failed to delete lead.") }
            )
        }
    }

    fun emitToast(message: String) {
        _toastEvents.tryEmit(message)
    }

    override fun onCleared() {
        messageGenJob?.cancel()
        websiteGenJob?.cancel()
        super.onCleared()
    }
}
