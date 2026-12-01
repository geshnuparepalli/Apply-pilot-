package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ApplicationRepository
import com.example.model.ApplicationStatus
import com.example.model.JobApplication
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "TrackerVM"

data class TrackerFilterState(
    val selectedStatus: ApplicationStatus? = null,
    val searchQuery: String = "",
    val feedbackMessage: String? = null
)

class TrackerViewModel(
    private val appRepo: ApplicationRepository,
    private val currentUserId: String
) : ViewModel() {

    val applicationsState: StateFlow<UiState<List<JobApplication>>> =
        appRepo.observeApplications(currentUserId)
            .map<List<JobApplication>, UiState<List<JobApplication>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing applications", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load applications"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _filterState = MutableStateFlow(TrackerFilterState())
    val filterState: StateFlow<TrackerFilterState> = _filterState.asStateFlow()

    fun selectStatusFilter(status: ApplicationStatus?) {
        _filterState.update {
            it.copy(selectedStatus = if (it.selectedStatus == status) null else status)
        }
    }

    fun updateSearchQuery(query: String) {
        _filterState.update { it.copy(searchQuery = query) }
    }

    fun updateStatusAndNotes(applicationId: String, status: ApplicationStatus, notes: String) {
        viewModelScope.launch {
            appRepo.updateApplicationStatus(currentUserId, applicationId, status, notes)
                .onSuccess {
                    _filterState.update { it.copy(feedbackMessage = "Updated status to ${status.label}") }
                }
                .onFailure { err ->
                    _filterState.update {
                        it.copy(feedbackMessage = err.localizedMessage ?: "Failed to update application")
                    }
                }
        }
    }

    fun deleteApplication(applicationId: String) {
        viewModelScope.launch {
            appRepo.deleteApplication(currentUserId, applicationId)
                .onSuccess {
                    _filterState.update { it.copy(feedbackMessage = "Application removed") }
                }
                .onFailure { err ->
                    _filterState.update {
                        it.copy(feedbackMessage = err.localizedMessage ?: "Failed to delete application")
                    }
                }
        }
    }

    fun clearFeedback() {
        _filterState.update { it.copy(feedbackMessage = null) }
    }
}
