package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ApplicationRepository
import com.example.data.AtsBoardClient
import com.example.data.AtsPdfEngine
import com.example.data.GeminiAiRepository
import com.example.data.ProfileRepository
import com.example.model.ApplicationStatus
import com.example.model.DiscoveredJob
import com.example.model.JobApplication
import com.example.model.MasterProfile
import com.example.model.SkillGroup
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface TailorPipelineStage {
    data object Idle : TailorPipelineStage
    data object FetchingUrl : TailorPipelineStage
    data object Tailoring : TailorPipelineStage
    data object Verifying : TailorPipelineStage
    data object Repairing : TailorPipelineStage
    data object CompilingPdf : TailorPipelineStage
    data object Ready : TailorPipelineStage
    data class Error(val message: String) : TailorPipelineStage
}

data class TailorUiState(
    val jobUrlInput: String = "",
    val jdTextInput: String = "",
    val companyHint: String = "",
    val roleHint: String = "",
    val sourceBoard: String = "DIRECT",
    val stage: TailorPipelineStage = TailorPipelineStage.Idle,
    val activeApplication: JobApplication? = null,
    val pdfFile: File? = null,
    val pdfPageCount: Int = 0,
    val pdfBitmaps: List<Bitmap> = emptyList(),
    val isSaving: Boolean = false,
    val bannerMessage: String? = null
)

class TailorViewModel(
    private val appRepo: ApplicationRepository,
    private val profileRepo: ProfileRepository,
    private val atsClient: AtsBoardClient,
    private val aiRepo: GeminiAiRepository,
    private val currentUserId: String
) : ViewModel() {

    val masterProfile: StateFlow<MasterProfile?> =
        profileRepo.observeMasterProfile(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(null)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _uiState = MutableStateFlow(TailorUiState())
    val uiState: StateFlow<TailorUiState> = _uiState.asStateFlow()

    fun updateJobUrl(url: String) {
        _uiState.update { it.copy(jobUrlInput = url) }
    }

    fun updateJdText(text: String) {
        _uiState.update { it.copy(jdTextInput = text) }
    }

    fun updateCompanyHint(company: String) {
        _uiState.update { it.copy(companyHint = company) }
    }

    fun updateRoleHint(role: String) {
        _uiState.update { it.copy(roleHint = role) }
    }

    fun resetToInput() {
        _uiState.update {
            it.copy(
                stage = TailorPipelineStage.Idle,
                activeApplication = null,
                pdfFile = null,
                pdfPageCount = 0,
                pdfBitmaps = emptyList(),
                bannerMessage = null
            )
        }
    }

    fun prepareFromDiscoveredJob(job: DiscoveredJob, appContext: Context? = null) {
        _uiState.update {
            TailorUiState(
                jobUrlInput = job.url,
                jdTextInput = job.descriptionText,
                companyHint = job.companyName,
                roleHint = job.title,
                sourceBoard = job.provider.name,
                stage = TailorPipelineStage.Idle
            )
        }
        if (appContext != null && masterProfile.value?.isSubstantial == true) {
            runFullPipeline(appContext)
        }
    }

    fun openExistingApplication(app: JobApplication, appContext: Context) {
        _uiState.update {
            TailorUiState(
                jobUrlInput = app.jobUrl,
                jdTextInput = app.jdText,
                companyHint = app.companyName,
                roleHint = app.roleTitle,
                sourceBoard = app.sourceBoard,
                stage = TailorPipelineStage.CompilingPdf,
                activeApplication = app
            )
        }
        viewModelScope.launch {
            val profile = masterProfile.value ?: MasterProfile(userId = currentUserId)
            compilePdfInternal(appContext, profile, app)
        }
    }

    fun fetchUrlIntoJd() {
        val url = _uiState.value.jobUrlInput.trim()
        if (url.isBlank()) {
            _uiState.update { it.copy(bannerMessage = "Paste a job posting URL first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(stage = TailorPipelineStage.FetchingUrl, bannerMessage = null) }
            val result = atsClient.fetchJobDescriptionFromUrl(url)
            result.onSuccess { text ->
                _uiState.update {
                    it.copy(
                        jdTextInput = text,
                        stage = TailorPipelineStage.Idle,
                        bannerMessage = "Job description extracted (${text.length} chars). Ready to tailor!"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        stage = TailorPipelineStage.Idle,
                        bannerMessage = err.localizedMessage ?: "Failed to fetch URL."
                    )
                }
            }
        }
    }

    fun runFullPipeline(appContext: Context) {
        val profile = masterProfile.value
        if (profile == null || !profile.isSubstantial) {
            _uiState.update {
                it.copy(
                    stage = TailorPipelineStage.Error(
                        "Your Master Profile is empty. Go to the Profile tab to load a starter profile or paste your resume first."
                    )
                )
            }
            return
        }

        val current = _uiState.value
        if (current.jdTextInput.trim().length < 40) {
            _uiState.update {
                it.copy(bannerMessage = "Paste a full Job Description (or fetch from a URL) first.")
            }
            return
        }

        viewModelScope.launch {
            try {
                _uiState.update { it.copy(stage = TailorPipelineStage.Tailoring, bannerMessage = null) }
                var tailored = aiRepo.tailorResume(profile, current.jdTextInput).getOrThrow()

                _uiState.update { it.copy(stage = TailorPipelineStage.Verifying) }
                var audit = aiRepo.verifyTailoredResume(profile, tailored).getOrThrow()

                if (!audit.passed && audit.violations.isNotEmpty()) {
                    _uiState.update { it.copy(stage = TailorPipelineStage.Repairing) }
                    tailored = aiRepo.repairTailoredResume(profile, current.jdTextInput, audit.violations).getOrThrow()
                    audit = aiRepo.verifyTailoredResume(profile, tailored).getOrThrow()
                }

                val resolvedCompany = current.companyHint.ifBlank { tailored.companyName }
                val resolvedRole = current.roleHint.ifBlank { tailored.roleTitle }

                val draftApp = JobApplication(
                    userId = currentUserId,
                    companyName = resolvedCompany,
                    roleTitle = resolvedRole,
                    jobUrl = current.jobUrlInput.trim(),
                    sourceBoard = current.sourceBoard,
                    jdText = current.jdTextInput,
                    status = ApplicationStatus.TAILORED.name,
                    fitScore = tailored.fitScore.toLong(),
                    matchedKeywords = tailored.matchedKeywords,
                    missingRequirements = tailored.missingRequirements,
                    tailoredSummary = tailored.tailoredSummary,
                    tailoredSkillGroups = tailored.tailoredSkillGroups,
                    tailoredExperience = tailored.tailoredExperience,
                    tailoredProjects = tailored.tailoredProjects,
                    coverLetter = tailored.coverLetter,
                    verificationPassed = audit.passed,
                    verificationViolations = audit.violations
                )

                val savedId = appRepo.createApplication(currentUserId, draftApp).getOrElse { "" }
                val persistedApp = if (savedId.isNotBlank()) draftApp.copy(id = savedId) else draftApp

                _uiState.update {
                    it.copy(
                        stage = TailorPipelineStage.CompilingPdf,
                        activeApplication = persistedApp
                    )
                }
                compilePdfInternal(appContext, profile, persistedApp)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        stage = TailorPipelineStage.Error(
                            e.localizedMessage ?: "Tailoring failed. Check network or try again."
                        )
                    )
                }
            }
        }
    }

    fun autoTrimToOnePage(appContext: Context) {
        val profile = masterProfile.value ?: return
        val app = _uiState.value.activeApplication ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(stage = TailorPipelineStage.Tailoring, bannerMessage = null) }
            val currentTailored = com.example.data.TailoredResumeResult(
                companyName = app.companyName,
                roleTitle = app.roleTitle,
                fitScore = app.fitScoreInt,
                matchedKeywords = app.matchedKeywords,
                missingRequirements = app.missingRequirements,
                tailoredSummary = app.tailoredSummary,
                tailoredSkillGroups = app.tailoredSkillGroups,
                tailoredExperience = app.tailoredExperience,
                tailoredProjects = app.tailoredProjects,
                coverLetter = app.coverLetter
            )
            val trimmedRes = aiRepo.trimToOnePage(profile, currentTailored)
            trimmedRes.onSuccess { trimmed ->
                val updatedApp = app.copy(
                    tailoredSummary = trimmed.tailoredSummary,
                    tailoredSkillGroups = trimmed.tailoredSkillGroups,
                    tailoredExperience = trimmed.tailoredExperience,
                    tailoredProjects = trimmed.tailoredProjects
                )
                if (updatedApp.id.isNotBlank()) {
                    appRepo.updateApplicationTailoring(currentUserId, updatedApp)
                }
                compilePdfInternal(appContext, profile, updatedApp)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        stage = TailorPipelineStage.Ready,
                        bannerMessage = err.localizedMessage ?: "Auto-trim failed."
                    )
                }
            }
        }
    }

    fun updateSummaryInline(appContext: Context, newSummary: String) {
        val app = _uiState.value.activeApplication ?: return
        val updated = app.copy(tailoredSummary = newSummary.trim())
        applyInlineEdit(appContext, updated)
    }

    fun updateBulletInline(appContext: Context, expIndex: Int, bulletIndex: Int, newBulletText: String) {
        val app = _uiState.value.activeApplication ?: return
        val updatedExp = app.tailoredExperience.mapIndexed { idx, exp ->
            if (idx != expIndex) exp
            else exp.copy(
                bullets = exp.bullets.mapIndexed { bIdx, b ->
                    if (bIdx != bulletIndex) b else b.copy(tailoredBullet = newBulletText.trim())
                }
            )
        }
        applyInlineEdit(appContext, app.copy(tailoredExperience = updatedExp))
    }

    fun updateSkillGroupInline(appContext: Context, groupIndex: Int, itemsCsv: String) {
        val app = _uiState.value.activeApplication ?: return
        val items = itemsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val updatedGroups = app.tailoredSkillGroups.mapIndexed { idx, g ->
            if (idx != groupIndex) g else SkillGroup(g.category, items)
        }
        applyInlineEdit(appContext, app.copy(tailoredSkillGroups = updatedGroups))
    }

    fun updateCoverLetterInline(newCoverLetter: String) {
        val app = _uiState.value.activeApplication ?: return
        val updated = app.copy(coverLetter = newCoverLetter)
        _uiState.update { it.copy(activeApplication = updated) }
        viewModelScope.launch {
            if (updated.id.isNotBlank()) {
                appRepo.updateApplicationTailoring(currentUserId, updated)
            }
        }
    }

    fun markAsApplied(notes: String) {
        val app = _uiState.value.activeApplication ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            if (app.id.isNotBlank()) {
                appRepo.updateApplicationStatus(currentUserId, app.id, ApplicationStatus.APPLIED, notes)
                    .onSuccess {
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                activeApplication = app.copy(status = ApplicationStatus.APPLIED.name, notes = notes),
                                bannerMessage = "Logged as Applied in your Tracker!"
                            )
                        }
                    }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(isSaving = false, bannerMessage = err.localizedMessage ?: "Update failed")
                        }
                    }
            } else {
                val created = app.copy(status = ApplicationStatus.APPLIED.name, notes = notes)
                appRepo.createApplication(currentUserId, created)
                    .onSuccess { id ->
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                activeApplication = created.copy(id = id),
                                bannerMessage = "Saved & marked as Applied!"
                            )
                        }
                    }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(isSaving = false, bannerMessage = err.localizedMessage ?: "Save failed")
                        }
                    }
            }
        }
    }

    private fun applyInlineEdit(appContext: Context, updated: JobApplication) {
        val profile = masterProfile.value ?: MasterProfile(userId = currentUserId)
        _uiState.update { it.copy(activeApplication = updated) }
        viewModelScope.launch {
            if (updated.id.isNotBlank()) {
                appRepo.updateApplicationTailoring(currentUserId, updated)
            }
            compilePdfInternal(appContext, profile, updated)
        }
    }

    private suspend fun compilePdfInternal(
        appContext: Context,
        profile: MasterProfile,
        app: JobApplication
    ) {
        val pdfRes = AtsPdfEngine.compileAndPreview(appContext, profile, app)
        pdfRes.onSuccess { compiled ->
            _uiState.update {
                it.copy(
                    stage = TailorPipelineStage.Ready,
                    activeApplication = app,
                    pdfFile = compiled.file,
                    pdfPageCount = compiled.pageCount,
                    pdfBitmaps = compiled.previewBitmaps
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    stage = TailorPipelineStage.Ready,
                    activeApplication = app,
                    bannerMessage = "PDF preview error: ${err.localizedMessage}"
                )
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }
}
