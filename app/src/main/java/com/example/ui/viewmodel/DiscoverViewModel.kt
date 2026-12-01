package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AtsBoardClient
import com.example.data.GeminiAiRepository
import com.example.data.ProfileRepository
import com.example.data.TargetCompanyRepository
import com.example.model.AtsProvider
import com.example.model.DiscoveredJob
import com.example.model.MasterProfile
import com.example.model.TargetCompany
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "DiscoverVM"

data class DiscoverFeedState(
    val isRefreshing: Boolean = false,
    val jobs: List<DiscoveredJob> = emptyList(),
    val searchQuery: String = "",
    val selectedCompanyFilter: String? = null,
    val boardErrors: List<String> = emptyList(),
    val statusMessage: String? = null
)

class DiscoverViewModel(
    private val companyRepo: TargetCompanyRepository,
    private val profileRepo: ProfileRepository,
    private val atsClient: AtsBoardClient,
    private val aiRepo: GeminiAiRepository,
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

    init {
        viewModelScope.launch {
            if (!hasSeeded) {
                hasSeeded = true
                companyRepo.seedDefaultCompaniesIfEmpty(currentUserId)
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
        val enabled = list.filter { it.enabled }
        if (enabled.isEmpty()) {
            _feedState.update { it.copy(isRefreshing = false, jobs = emptyList(), boardErrors = emptyList()) }
            return
        }

        viewModelScope.launch {
            _feedState.update { it.copy(isRefreshing = true, boardErrors = emptyList()) }
            val errors = mutableListOf<String>()
            val results = enabled.map { company ->
                async {
                    val res = atsClient.fetchJobsForCompany(company)
                    res.fold(
                        onSuccess = { it },
                        onFailure = { err ->
                            synchronized(errors) {
                                errors.add("${company.companyName}: ${err.localizedMessage ?: "Fetch failed"}")
                            }
                            emptyList()
                        }
                    )
                }
            }.awaitAll().flatten()

            _feedState.update { state ->
                state.copy(
                    isRefreshing = false,
                    jobs = results,
                    boardErrors = errors
                )
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _feedState.update { it.copy(searchQuery = query) }
    }

    fun selectCompanyFilter(companyName: String?) {
        _feedState.update {
            it.copy(selectedCompanyFilter = if (it.selectedCompanyFilter == companyName) null else companyName)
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
            _feedState.update { state ->
                state.copy(jobs = state.jobs.map {
                    if (it.externalId == job.externalId) it.copy(isScoring = true) else it
                })
            }

            val res = aiRepo.scoreJobFit(profile, job.title, job.companyName, job.descriptionText)
            res.onSuccess { fit ->
                _feedState.update { state ->
                    state.copy(jobs = state.jobs.map {
                        if (it.externalId == job.externalId) {
                            it.copy(fitScore = fit.score, fitSummary = fit.summary, isScoring = false)
                        } else it
                    })
                }
            }.onFailure { err ->
                _feedState.update { state ->
                    state.copy(
                        jobs = state.jobs.map {
                            if (it.externalId == job.externalId) it.copy(isScoring = false) else it
                        },
                        statusMessage = err.localizedMessage ?: "Fit scoring failed"
                    )
                }
            }
        }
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
        toScore.forEach { scoreSingleJob(it) }
    }

    fun clearStatusMessage() {
        _feedState.update { it.copy(statusMessage = null) }
    }
}
