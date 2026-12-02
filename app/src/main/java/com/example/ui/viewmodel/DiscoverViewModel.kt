package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AtsBoardClient
import com.example.data.AppCheckBlockedException
import com.example.data.DiscoverPreferences
import com.example.data.DiscoverUserPrefs
import com.example.data.GeminiAiRepository
import com.example.data.JobMatchFilters
import com.example.data.ProfileRepository
import com.example.data.TargetCompanyRepository
import com.example.model.AtsProvider
import com.example.model.DiscoveredJob
import com.example.model.MasterProfile
import com.example.model.TargetCompany
import com.example.model.TargetCountry
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "DiscoverVM"

data class DiscoverFeedState(
    val isRefreshing: Boolean = false,
    val jobs: List<DiscoveredJob> = emptyList(),
    val rawScannedCount: Int = 0,
    val searchQuery: String = "",
    val selectedCompanyFilter: String? = null,
    val selectedSourceFilter: AtsProvider? = null,
    val selectedCountry: TargetCountry = TargetCountry.WORLDWIDE,
    val includeRemote: Boolean = true,
    val onlyTargetRoles: Boolean = true,
    val enableAtsBoards: Boolean = true,
    val enableLinkedIn: Boolean = true,
    val enableIndeed: Boolean = true,
    val enableNaukri: Boolean = true,
    val enableRemoteBoards: Boolean = true,
    val targetRoles: List<String> = emptyList(),
    val boardErrors: List<String> = emptyList(),
    val statusMessage: String? = null,
    val needsApiKeySetup: Boolean = false
)

class DiscoverViewModel(
    private val companyRepo: TargetCompanyRepository,
    private val profileRepo: ProfileRepository,
    private val atsClient: AtsBoardClient,
    private val aiRepo: GeminiAiRepository,
    private val discoverPrefs: DiscoverPreferences,
    private val currentUserId: String
) : ViewModel() {

    val companiesState: StateFlow<UiState<List<TargetCompany>>> =
        companyRepo.observeTargetCompanies(currentUserId)
            .map<List<TargetCompany>, UiState<List<TargetCompany>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing target companies", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load target companies"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val masterProfile: StateFlow<MasterProfile?> =
        profileRepo.observeMasterProfile(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing master profile", firestoreError ?: error)
                emit(null)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _feedState = MutableStateFlow(DiscoverFeedState())
    val feedState: StateFlow<DiscoverFeedState> = _feedState.asStateFlow()

    private var hasSeeded = false
    private var hasInitialFetched = false
    private var lastSyncedProfileRoles: List<String> = emptyList()
    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            if (!hasSeeded) {
                hasSeeded = true
                companyRepo.seedDefaultCompaniesIfEmpty(currentUserId)
            }

            val initialPrefs = discoverPrefs.prefsFlow.first()
            _feedState.update {
                it.copy(
                    selectedCountry = initialPrefs.selectedCountry,
                    includeRemote = initialPrefs.includeRemote,
                    onlyTargetRoles = initialPrefs.onlyTargetRoles,
                    enableAtsBoards = initialPrefs.enableAtsBoards,
                    enableLinkedIn = initialPrefs.enableLinkedIn,
                    enableIndeed = initialPrefs.enableIndeed,
                    enableNaukri = initialPrefs.enableNaukri,
                    enableRemoteBoards = initialPrefs.enableRemoteBoards,
                    targetRoles = initialPrefs.fallbackTargetRoles
                )
            }

            launch {
                combine(
                    discoverPrefs.prefsFlow,
                    masterProfile
                ) { prefs, profile ->
                    prefs to profile
                }.collect { (prefs, profile) ->
                    val profileRoles = profile?.targetRoles
                        ?.map { it.trim() }
                        ?.filter { it.isNotEmpty() }
                        .orEmpty()
                    val resolvedRoles = if (profileRoles.isNotEmpty()) {
                        profileRoles
                    } else {
                        prefs.fallbackTargetRoles
                    }
                    val rolesChanged = resolvedRoles != lastSyncedProfileRoles
                    lastSyncedProfileRoles = resolvedRoles
                    val hasCustomKey = prefs.customGeminiApiKey.isNotBlank()

                    _feedState.update { state ->
                        val clearKeyPrompt = hasCustomKey && state.needsApiKeySetup
                        state.copy(
                            selectedCountry = prefs.selectedCountry,
                            includeRemote = prefs.includeRemote,
                            onlyTargetRoles = prefs.onlyTargetRoles,
                            enableAtsBoards = prefs.enableAtsBoards,
                            enableLinkedIn = prefs.enableLinkedIn,
                            enableIndeed = prefs.enableIndeed,
                            enableNaukri = prefs.enableNaukri,
                            enableRemoteBoards = prefs.enableRemoteBoards,
                            targetRoles = resolvedRoles,
                            needsApiKeySetup = if (clearKeyPrompt) false else state.needsApiKeySetup,
                            statusMessage = if (clearKeyPrompt) null else state.statusMessage
                        )
                    }

                    if (rolesChanged && hasInitialFetched) {
                        refreshBoards()
                    }
                }
            }

            companiesState.collect { state ->
                if (state is UiState.Success && !hasInitialFetched && state.data.isNotEmpty()) {
                    hasInitialFetched = true
                    refreshBoards(state.data)
                }
            }
        }
    }

    fun refreshBoards(companies: List<TargetCompany>? = null) {
        val list = companies ?: (companiesState.value as? UiState.Success)?.data ?: emptyList()
        val snapshot = _feedState.value
        val activeRoles = snapshot.targetRoles.map { it.trim() }.filter { it.isNotEmpty() }

        if (snapshot.onlyTargetRoles && activeRoles.isEmpty()) {
            refreshJob?.cancel()
            _feedState.update {
                it.copy(
                    isRefreshing = false,
                    jobs = emptyList(),
                    rawScannedCount = 0,
                    boardErrors = emptyList()
                )
            }
            return
        }

        val enabledCompanies = if (snapshot.enableAtsBoards) list.filter { it.enabled } else emptyList()
        val hasAnySource = enabledCompanies.isNotEmpty() ||
            snapshot.enableLinkedIn ||
            snapshot.enableIndeed ||
            snapshot.enableNaukri ||
            snapshot.enableRemoteBoards
        if (!hasAnySource) {
            refreshJob?.cancel()
            _feedState.update {
                it.copy(
                    isRefreshing = false,
                    jobs = emptyList(),
                    rawScannedCount = 0,
                    boardErrors = emptyList()
                )
            }
            return
        }

        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _feedState.update { it.copy(isRefreshing = true, boardErrors = emptyList()) }
            val errors = mutableListOf<String>()

            // 1. Company ATS boards (Greenhouse, Lever, Ashby)
            val atsDeferred = enabledCompanies.map { company ->
                async {
                    atsClient.fetchJobsForCompany(company).fold(
                        onSuccess = { it },
                        onFailure = { err ->
                            synchronized(errors) {
                                errors.add("${company.companyName}: ${err.localizedMessage ?: "Fetch failed"}")
                            }
                            emptyList()
                        }
                    )
                }
            }

            // Determine role queries for LinkedIn & Indeed scraping
            val searchQueries = if (activeRoles.isNotEmpty()) {
                activeRoles.take(3)
            } else {
                listOfNotNull(snapshot.searchQuery.trim().takeIf { it.isNotBlank() })
            }

            // 2. LinkedIn Guest API scraping
            val linkedInDeferred = if (snapshot.enableLinkedIn && searchQueries.isNotEmpty()) {
                searchQueries.map { roleQuery ->
                    async {
                        atsClient.fetchLinkedInJobs(
                            roleQuery = roleQuery,
                            country = snapshot.selectedCountry,
                            includeRemote = snapshot.includeRemote
                        ).fold(
                            onSuccess = { it },
                            onFailure = { err ->
                                synchronized(errors) {
                                    val msg = "LinkedIn ($roleQuery): ${err.localizedMessage ?: "Fetch failed"}"
                                    if (errors.none { it.startsWith("LinkedIn") }) {
                                        errors.add(msg)
                                    }
                                }
                                emptyList()
                            }
                        )
                    }
                }
            } else {
                emptyList()
            }

            // 3. Indeed RSS / Public scraping
            val indeedDeferred = if (snapshot.enableIndeed && searchQueries.isNotEmpty()) {
                searchQueries.map { roleQuery ->
                    async {
                        atsClient.fetchIndeedJobs(
                            roleQuery = roleQuery,
                            country = snapshot.selectedCountry,
                            includeRemote = snapshot.includeRemote
                        ).fold(
                            onSuccess = { it },
                            onFailure = { err ->
                                synchronized(errors) {
                                    val msg = "Indeed ($roleQuery): ${err.localizedMessage ?: "Fetch failed"}"
                                    if (errors.none { it.startsWith("Indeed") }) {
                                        errors.add(msg)
                                    }
                                }
                                emptyList()
                            }
                        )
                    }
                }
            } else {
                emptyList()
            }

            // 4. Naukri Job API / Public scraping
            val naukriDeferred = if (snapshot.enableNaukri && searchQueries.isNotEmpty()) {
                searchQueries.map { roleQuery ->
                    async {
                        atsClient.fetchNaukriJobs(
                            roleQuery = roleQuery,
                            country = snapshot.selectedCountry,
                            includeRemote = snapshot.includeRemote
                        ).fold(
                            onSuccess = { it },
                            onFailure = { err ->
                                synchronized(errors) {
                                    val msg = "Naukri ($roleQuery): ${err.localizedMessage ?: "Fetch failed"}"
                                    if (errors.none { it.startsWith("Naukri") }) {
                                        errors.add(msg)
                                    }
                                }
                                emptyList()
                            }
                        )
                    }
                }
            } else {
                emptyList()
            }

            // 5. Remotive & Arbeitnow public remote-friendly job feeds
            val remotiveQueries = if (searchQueries.isNotEmpty()) searchQueries else listOf("")
            val remotiveDeferred = if (snapshot.enableRemoteBoards) {
                remotiveQueries.map { roleQuery ->
                    async {
                        atsClient.fetchRemotiveJobs(roleQuery).fold(
                            onSuccess = { it },
                            onFailure = { err ->
                                synchronized(errors) {
                                    if (errors.none { it.startsWith("Remotive") }) {
                                        errors.add("Remotive: ${err.localizedMessage ?: "Fetch failed"}")
                                    }
                                }
                                emptyList()
                            }
                        )
                    }
                }
            } else {
                emptyList()
            }

            val arbeitnowDeferred = if (snapshot.enableRemoteBoards) {
                async {
                    atsClient.fetchArbeitnowJobs().fold(
                        onSuccess = { it },
                        onFailure = { err ->
                            synchronized(errors) {
                                if (errors.none { it.startsWith("Arbeitnow") }) {
                                    errors.add("Arbeitnow: ${err.localizedMessage ?: "Fetch failed"}")
                                }
                            }
                            emptyList()
                        }
                    )
                }
            } else {
                null
            }

            val rawAts = atsDeferred.awaitAll().flatten()
            val rawLinkedIn = linkedInDeferred.awaitAll().flatten()
            val rawIndeed = indeedDeferred.awaitAll().flatten()
            val rawNaukri = naukriDeferred.awaitAll().flatten()
            val rawRemotive = remotiveDeferred.awaitAll().flatten()
            val rawArbeitnow = arbeitnowDeferred?.await().orEmpty()

            val allRaw = (rawLinkedIn + rawNaukri + rawIndeed + rawRemotive + rawArbeitnow + rawAts)
                .distinctBy { it.externalId }

            val filtered = allRaw.filter { job ->
                val roleMatch = if (snapshot.onlyTargetRoles && activeRoles.isNotEmpty()) {
                    JobMatchFilters.matchesTargetRoles(
                        title = job.title,
                        department = job.department,
                        targetRoles = activeRoles
                    )
                } else {
                    true
                }

                val countryMatch = JobMatchFilters.matchesTargetCountry(
                    location = job.location,
                    country = snapshot.selectedCountry,
                    includeRemote = snapshot.includeRemote
                )

                roleMatch && countryMatch
            }

            _feedState.update { state ->
                state.copy(
                    isRefreshing = false,
                    jobs = filtered,
                    rawScannedCount = allRaw.size,
                    boardErrors = errors
                )
            }
        }
    }

    fun selectCountry(country: TargetCountry) {
        viewModelScope.launch {
            discoverPrefs.setCountry(country)
            _feedState.update { it.copy(selectedCountry = country) }
            refreshBoards()
        }
    }

    fun toggleIncludeRemote(include: Boolean) {
        viewModelScope.launch {
            discoverPrefs.setIncludeRemote(include)
            _feedState.update { it.copy(includeRemote = include) }
            refreshBoards()
        }
    }

    fun toggleOnlyTargetRoles(only: Boolean) {
        viewModelScope.launch {
            discoverPrefs.setOnlyTargetRoles(only)
            _feedState.update { it.copy(onlyTargetRoles = only) }
            refreshBoards()
        }
    }

    fun toggleSourceAtsBoards() {
        val next = !_feedState.value.enableAtsBoards
        updateSources(
            ats = next,
            linkedIn = _feedState.value.enableLinkedIn,
            indeed = _feedState.value.enableIndeed,
            naukri = _feedState.value.enableNaukri,
            remoteBoards = _feedState.value.enableRemoteBoards
        )
    }

    fun toggleSourceLinkedIn() {
        val next = !_feedState.value.enableLinkedIn
        updateSources(
            ats = _feedState.value.enableAtsBoards,
            linkedIn = next,
            indeed = _feedState.value.enableIndeed,
            naukri = _feedState.value.enableNaukri,
            remoteBoards = _feedState.value.enableRemoteBoards
        )
    }

    fun toggleSourceIndeed() {
        val next = !_feedState.value.enableIndeed
        updateSources(
            ats = _feedState.value.enableAtsBoards,
            linkedIn = _feedState.value.enableLinkedIn,
            indeed = next,
            naukri = _feedState.value.enableNaukri,
            remoteBoards = _feedState.value.enableRemoteBoards
        )
    }

    fun toggleSourceNaukri() {
        val next = !_feedState.value.enableNaukri
        updateSources(
            ats = _feedState.value.enableAtsBoards,
            linkedIn = _feedState.value.enableLinkedIn,
            indeed = _feedState.value.enableIndeed,
            naukri = next,
            remoteBoards = _feedState.value.enableRemoteBoards
        )
    }

    fun toggleSourceRemoteBoards() {
        val next = !_feedState.value.enableRemoteBoards
        updateSources(
            ats = _feedState.value.enableAtsBoards,
            linkedIn = _feedState.value.enableLinkedIn,
            indeed = _feedState.value.enableIndeed,
            naukri = _feedState.value.enableNaukri,
            remoteBoards = next
        )
    }

    private fun updateSources(
        ats: Boolean,
        linkedIn: Boolean,
        indeed: Boolean,
        naukri: Boolean,
        remoteBoards: Boolean
    ) {
        viewModelScope.launch {
            discoverPrefs.setSources(
                ats = ats,
                linkedIn = linkedIn,
                indeed = indeed,
                naukri = naukri,
                remoteBoards = remoteBoards
            )
            _feedState.update {
                it.copy(
                    enableAtsBoards = ats,
                    enableLinkedIn = linkedIn,
                    enableIndeed = indeed,
                    enableNaukri = naukri,
                    enableRemoteBoards = remoteBoards,
                    selectedSourceFilter = null
                )
            }
            refreshBoards()
        }
    }

    fun addTargetRole(role: String) {
        val clean = role.trim()
        if (clean.isBlank()) return
        val current = _feedState.value.targetRoles
        if (current.any { it.equals(clean, ignoreCase = true) }) return
        val updated = current + clean
        persistTargetRoles(updated)
    }

    fun removeTargetRole(role: String) {
        val updated = _feedState.value.targetRoles.filterNot { it.equals(role, ignoreCase = true) }
        persistTargetRoles(updated)
    }

    private fun persistTargetRoles(updatedRoles: List<String>) {
        lastSyncedProfileRoles = updatedRoles
        _feedState.update { it.copy(targetRoles = updatedRoles) }
        viewModelScope.launch {
            discoverPrefs.setFallbackTargetRoles(updatedRoles)
            val profile = masterProfile.value
            if (profile != null) {
                profileRepo.saveMasterProfile(currentUserId, profile.copy(targetRoles = updatedRoles))
            }
            refreshBoards()
        }
    }

    fun updateSearchQuery(query: String) {
        _feedState.update { it.copy(searchQuery = query) }
    }

    fun selectCompanyFilter(companyName: String?) {
        _feedState.update {
            it.copy(
                selectedCompanyFilter = if (it.selectedCompanyFilter == companyName) null else companyName,
                selectedSourceFilter = null
            )
        }
    }

    fun selectSourceFilter(provider: AtsProvider?) {
        _feedState.update {
            it.copy(
                selectedSourceFilter = if (it.selectedSourceFilter == provider) null else provider,
                selectedCompanyFilter = null
            )
        }
    }

    fun addCompany(name: String, slug: String, provider: AtsProvider) {
        viewModelScope.launch {
            val res = companyRepo.addTargetCompany(currentUserId, name, slug, provider)
            res.onSuccess {
                _feedState.update { it.copy(statusMessage = "Added $name (${provider.label})") }
                val updated = (companiesState.value as? UiState.Success)?.data.orEmpty()
                if (updated.isNotEmpty()) refreshBoards(updated)
            }.onFailure { err ->
                _feedState.update { it.copy(statusMessage = err.localizedMessage ?: "Failed to add company") }
            }
        }
    }

    fun toggleCompany(company: TargetCompany) {
        viewModelScope.launch {
            companyRepo.toggleCompanyEnabled(currentUserId, company.id, !company.enabled)
        }
    }

    fun deleteCompany(companyId: String) {
        viewModelScope.launch {
            companyRepo.deleteTargetCompany(currentUserId, companyId)
        }
    }

    fun scoreSingleJob(job: DiscoveredJob) {
        val profile = masterProfile.value
        if (profile == null || !profile.isSubstantial) {
            _feedState.update {
                it.copy(statusMessage = "Set up your Master Profile first to compute accurate Fit Scores.")
            }
            return
        }

        viewModelScope.launch {
            scoreJobSuspend(job, profile)
        }
    }

    private suspend fun scoreJobSuspend(job: DiscoveredJob, profile: MasterProfile): Throwable? {
        _feedState.update { state ->
            state.copy(jobs = state.jobs.map {
                if (it.externalId == job.externalId) it.copy(isScoring = true) else it
            })
        }

        val fullDesc = if (job.needsFullDescription || job.descriptionText.length < 220) {
            atsClient.hydrateJobDescription(job).getOrDefault(job.descriptionText)
        } else {
            job.descriptionText
        }

        val res = aiRepo.scoreJobFit(profile, job.title, job.companyName, fullDesc)
        res.onSuccess { fit ->
            _feedState.update { state ->
                state.copy(
                    jobs = state.jobs.map {
                        if (it.externalId == job.externalId) {
                            it.copy(
                                descriptionText = fullDesc,
                                needsFullDescription = false,
                                fitScore = fit.score,
                                fitSummary = fit.summary,
                                isScoring = false
                            )
                        } else it
                    },
                    needsApiKeySetup = false
                )
            }
        }.onFailure { err ->
            val msg = err.message.orEmpty()
            val keyPrompt = err is AppCheckBlockedException ||
                msg.contains("app check", ignoreCase = true) ||
                msg.contains("api key", ignoreCase = true)
            _feedState.update { state ->
                state.copy(
                    jobs = state.jobs.map {
                        if (it.externalId == job.externalId) it.copy(isScoring = false) else it
                    },
                    statusMessage = err.localizedMessage ?: "Fit scoring failed",
                    needsApiKeySetup = keyPrompt
                )
            }
            return err
        }
        return null
    }

    fun scoreVisibleTopJobs() {
        val profile = masterProfile.value
        if (profile == null || !profile.isSubstantial) {
            _feedState.update {
                it.copy(statusMessage = "Set up your Master Profile in the Profile tab before scoring jobs.")
            }
            return
        }
        val toScore = _feedState.value.jobs
            .filter { it.fitScore == null && !it.isScoring }
            .take(5)
        if (toScore.isEmpty()) return

        viewModelScope.launch {
            for (job in toScore) {
                val err = scoreJobSuspend(job, profile)
                if (err != null) {
                    val msg = err.message.orEmpty().lowercase()
                    if (err is AppCheckBlockedException ||
                        msg.contains("app check") ||
                        msg.contains("api key") ||
                        msg.contains("too many attempts")
                    ) {
                        break
                    }
                }
            }
        }
    }

    fun clearStatusMessage() {
        _feedState.update { it.copy(statusMessage = null, needsApiKeySetup = false) }
    }

    fun clearBoardErrors() {
        _feedState.update { it.copy(boardErrors = emptyList()) }
    }
}
