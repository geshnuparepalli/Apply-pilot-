package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ExtractedResumeInput
import com.example.data.GeminiAiRepository
import com.example.data.ProfileRepository
import com.example.data.ResumeFileExtractor
import com.example.model.EducationItem
import com.example.model.FaqItem
import com.example.model.MasterProfile
import com.example.model.ProjectItem
import com.example.model.SkillGroup
import com.example.model.StarterProfileFactory
import com.example.model.UiState
import com.example.model.WorkExperience
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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
import java.util.UUID

private const val TAG = "ProfileVM"

data class ProfileActionState(
    val isSaving: Boolean = false,
    val isParsingResume: Boolean = false,
    val message: String? = null
)

class ProfileViewModel(
    private val profileRepo: ProfileRepository,
    private val aiRepo: GeminiAiRepository,
    private val currentUserId: String
) : ViewModel() {

    val profileState: StateFlow<UiState<MasterProfile?>> =
        profileRepo.observeMasterProfile(currentUserId)
            .map<MasterProfile?, UiState<MasterProfile?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing profile", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load Master Profile"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _actionState = MutableStateFlow(ProfileActionState())
    val actionState: StateFlow<ProfileActionState> = _actionState.asStateFlow()

    private fun currentOrEmptyProfile(): MasterProfile {
        val user = Firebase.auth.currentUser
        return (profileState.value as? UiState.Success)?.data ?: MasterProfile(
            userId = currentUserId,
            fullName = user?.displayName.orEmpty(),
            email = user?.email.orEmpty()
        )
    }

    fun loadStarterProfile() {
        val user = Firebase.auth.currentUser
        val sample = StarterProfileFactory.sampleProfile(
            userId = currentUserId,
            userEmail = user?.email.orEmpty(),
            userName = user?.displayName.orEmpty()
        )
        saveProfile(sample, "Starter Master Profile loaded!")
    }

    fun parseAndImportResume(rawText: String, onComplete: () -> Unit) {
        if (rawText.trim().length < 40) {
            _actionState.update { it.copy(message = "Paste your resume text (at least a few lines) first.") }
            return
        }
        viewModelScope.launch {
            _actionState.update { it.copy(isParsingResume = true, message = null) }
            val existing = currentOrEmptyProfile()
            val fallbackEmail = existing.email.ifBlank { Firebase.auth.currentUser?.email.orEmpty() }
            val parsedRes = aiRepo.parseMasterProfileFromText(
                rawResumeText = rawText,
                userId = currentUserId,
                fallbackEmail = fallbackEmail,
                existingFaqs = existing.faqs
            )
            parsedRes.onSuccess { parsed ->
                profileRepo.saveMasterProfile(currentUserId, parsed)
                    .onSuccess {
                        _actionState.update {
                            it.copy(isParsingResume = false, message = "Resume parsed into Master Knowledge Base!")
                        }
                        onComplete()
                    }
                    .onFailure { err ->
                        _actionState.update {
                            it.copy(isParsingResume = false, message = err.localizedMessage ?: "Failed to save parsed profile")
                        }
                    }
            }.onFailure { err ->
                _actionState.update {
                    it.copy(isParsingResume = false, message = err.localizedMessage ?: "Resume parsing failed")
                }
            }
        }
    }

    fun importResumeFromUri(context: Context, uri: Uri, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _actionState.update { it.copy(isParsingResume = true, message = null) }
            val extractedRes = ResumeFileExtractor.extract(context.applicationContext, uri)
            val extracted = extractedRes.getOrElse { err ->
                _actionState.update {
                    it.copy(
                        isParsingResume = false,
                        message = err.localizedMessage ?: "Could not read the selected resume file."
                    )
                }
                return@launch
            }

            val existing = currentOrEmptyProfile()
            val fallbackEmail = existing.email.ifBlank { Firebase.auth.currentUser?.email.orEmpty() }

            val parsedRes = when (extracted) {
                is ExtractedResumeInput.Pdf -> aiRepo.parseMasterProfileFromPdf(
                    pdfBytes = extracted.bytes,
                    userId = currentUserId,
                    fallbackEmail = fallbackEmail,
                    existingFaqs = existing.faqs
                )
                is ExtractedResumeInput.Text -> aiRepo.parseMasterProfileFromText(
                    rawResumeText = extracted.text,
                    userId = currentUserId,
                    fallbackEmail = fallbackEmail,
                    existingFaqs = existing.faqs
                )
            }

            parsedRes.onSuccess { parsed ->
                profileRepo.saveMasterProfile(currentUserId, parsed)
                    .onSuccess {
                        _actionState.update {
                            it.copy(
                                isParsingResume = false,
                                message = "Imported \"${extracted.fileName}\" into your Master Knowledge Base!"
                            )
                        }
                        onComplete()
                    }
                    .onFailure { err ->
                        _actionState.update {
                            it.copy(isParsingResume = false, message = err.localizedMessage ?: "Failed to save parsed profile")
                        }
                    }
            }.onFailure { err ->
                _actionState.update {
                    it.copy(isParsingResume = false, message = err.localizedMessage ?: "Gemini could not parse ${extracted.fileName}")
                }
            }
        }
    }

    fun updateContactAndSummary(
        fullName: String,
        email: String,
        phone: String,
        location: String,
        linkedinUrl: String,
        githubUrl: String,
        portfolioUrl: String,
        baseSummary: String,
        targetRolesCsv: String
    ) {
        val current = currentOrEmptyProfile()
        val updated = current.copy(
            fullName = fullName.trim(),
            email = email.trim(),
            phone = phone.trim(),
            location = location.trim(),
            linkedinUrl = linkedinUrl.trim(),
            githubUrl = githubUrl.trim(),
            portfolioUrl = portfolioUrl.trim(),
            baseSummary = baseSummary.trim(),
            targetRoles = targetRolesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        )
        saveProfile(updated, "Contact & summary saved")
    }

    fun upsertExperience(exp: WorkExperience) {
        val current = currentOrEmptyProfile()
        val id = exp.id.ifBlank { "exp_${UUID.randomUUID().toString().take(8)}" }
        val item = exp.copy(id = id)
        val exists = current.experiences.any { it.id == id }
        val updatedList = if (exists) {
            current.experiences.map { if (it.id == id) item else it }
        } else {
            listOf(item) + current.experiences
        }
        saveProfile(current.copy(experiences = updatedList), "Experience saved")
    }

    fun deleteExperience(expId: String) {
        val current = currentOrEmptyProfile()
        saveProfile(current.copy(experiences = current.experiences.filterNot { it.id == expId }), "Experience removed")
    }

    fun upsertSkillGroup(category: String, itemsCsv: String, replaceCategory: String? = null) {
        val current = currentOrEmptyProfile()
        val cleanCat = category.trim()
        val items = itemsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanCat.isBlank() || items.isEmpty()) return
        val newGroup = SkillGroup(cleanCat, items)
        val targetMatch = replaceCategory ?: cleanCat
        val exists = current.skillGroups.any { it.category.equals(targetMatch, ignoreCase = true) }
        val updatedList = if (exists) {
            current.skillGroups.map { if (it.category.equals(targetMatch, ignoreCase = true)) newGroup else it }
        } else {
            current.skillGroups + newGroup
        }
        saveProfile(current.copy(skillGroups = updatedList), "Skills updated")
    }

    fun deleteSkillGroup(category: String) {
        val current = currentOrEmptyProfile()
        saveProfile(current.copy(skillGroups = current.skillGroups.filterNot { it.category == category }), "Skill group removed")
    }

    fun upsertProject(project: ProjectItem) {
        val current = currentOrEmptyProfile()
        val id = project.id.ifBlank { "proj_${UUID.randomUUID().toString().take(8)}" }
        val item = project.copy(id = id)
        val exists = current.projects.any { it.id == id }
        val updatedList = if (exists) {
            current.projects.map { if (it.id == id) item else it }
        } else {
            current.projects + item
        }
        saveProfile(current.copy(projects = updatedList), "Project saved")
    }

    fun deleteProject(projectId: String) {
        val current = currentOrEmptyProfile()
        saveProfile(current.copy(projects = current.projects.filterNot { it.id == projectId }), "Project removed")
    }

    fun upsertEducation(edu: EducationItem) {
        val current = currentOrEmptyProfile()
        val id = edu.id.ifBlank { "edu_${UUID.randomUUID().toString().take(8)}" }
        val item = edu.copy(id = id)
        val exists = current.education.any { it.id == id }
        val updatedList = if (exists) {
            current.education.map { if (it.id == id) item else it }
        } else {
            current.education + item
        }
        saveProfile(current.copy(education = updatedList), "Education saved")
    }

    fun deleteEducation(eduId: String) {
        val current = currentOrEmptyProfile()
        saveProfile(current.copy(education = current.education.filterNot { it.id == eduId }), "Education removed")
    }

    fun upsertFaq(faq: FaqItem) {
        val current = currentOrEmptyProfile()
        val id = faq.id.ifBlank { "faq_${UUID.randomUUID().toString().take(8)}" }
        val item = faq.copy(id = id)
        val exists = current.faqs.any { it.id == id }
        val updatedList = if (exists) {
            current.faqs.map { if (it.id == id) item else it }
        } else {
            current.faqs + item
        }
        saveProfile(current.copy(faqs = updatedList), "FAQ saved")
    }

    fun deleteFaq(faqId: String) {
        val current = currentOrEmptyProfile()
        saveProfile(current.copy(faqs = current.faqs.filterNot { it.id == faqId }), "FAQ removed")
    }

    private fun saveProfile(profile: MasterProfile, successMessage: String) {
        viewModelScope.launch {
            _actionState.update { it.copy(isSaving = true, message = null) }
            profileRepo.saveMasterProfile(currentUserId, profile)
                .onSuccess {
                    _actionState.update { it.copy(isSaving = false, message = successMessage) }
                }
                .onFailure { err ->
                    _actionState.update {
                        it.copy(isSaving = false, message = err.localizedMessage ?: "Failed to save profile")
                    }
                }
        }
    }

    fun clearMessage() {
        _actionState.update { it.copy(message = null) }
    }
}
