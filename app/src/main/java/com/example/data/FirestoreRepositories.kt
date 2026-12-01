package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.model.ApplicationStatus
import com.example.model.AtsProvider
import com.example.model.CuratedBoards
import com.example.model.JobApplication
import com.example.model.MasterProfile
import com.example.model.ProjectItem
import com.example.model.SkillGroup
import com.example.model.TailoredExperience
import com.example.model.TargetCompany
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUid: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google.")
        check(uid == expectedUid) { "Active user changed; refusing cross-user access." }
        return uid
    }

    fun observeMasterProfile(userId: String): Flow<MasterProfile?> = flow {
        requireUserId(userId)
        val docPath = "users/$userId/profile/master"
        emitAll(
            db.collection("users").document(userId).collection("profile").document("master")
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        MasterProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docPath)
                    }
                    throw error
                }
        )
    }

    suspend fun saveMasterProfile(userId: String, profile: MasterProfile): Result<Unit> {
        val docPath = "users/$userId/profile/master"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("profile").document("master")
            val existing = docRef.get().await()

            val experiencesMap = profile.experiences.take(25).map { exp ->
                mapOf(
                    "id" to exp.id,
                    "company" to exp.company.take(120),
                    "role" to exp.role.take(120),
                    "location" to exp.location.take(120),
                    "startDate" to exp.startDate.take(40),
                    "endDate" to exp.endDate.take(40),
                    "bullets" to exp.bullets.take(15).map { it.take(400) }
                )
            }
            val projectsMap = profile.projects.take(20).map { proj ->
                mapOf(
                    "id" to proj.id,
                    "name" to proj.name.take(120),
                    "url" to proj.url.take(300),
                    "description" to proj.description.take(500)
                )
            }
            val skillsMap = profile.skillGroups.take(15).map { sg ->
                mapOf(
                    "category" to sg.category.take(80),
                    "items" to sg.items.take(30).map { it.take(80) }
                )
            }
            val eduMap = profile.education.take(10).map { ed ->
                mapOf(
                    "id" to ed.id,
                    "institution" to ed.institution.take(140),
                    "degree" to ed.degree.take(140),
                    "dates" to ed.dates.take(60),
                    "details" to ed.details.take(200)
                )
            }
            val faqMap = profile.faqs.take(30).map { faq ->
                mapOf(
                    "id" to faq.id,
                    "question" to faq.question.take(160),
                    "answer" to faq.answer.take(1200)
                )
            }

            if (existing.exists()) {
                val updatePayload = mapOf(
                    "fullName" to profile.fullName.take(120),
                    "email" to profile.email.take(160),
                    "phone" to profile.phone.take(40),
                    "location" to profile.location.take(120),
                    "linkedinUrl" to profile.linkedinUrl.take(300),
                    "githubUrl" to profile.githubUrl.take(300),
                    "portfolioUrl" to profile.portfolioUrl.take(300),
                    "baseSummary" to profile.baseSummary.take(1200),
                    "targetRoles" to profile.targetRoles.take(20).map { it.take(100) },
                    "experiences" to experiencesMap,
                    "projects" to projectsMap,
                    "skillGroups" to skillsMap,
                    "education" to eduMap,
                    "faqs" to faqMap,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "fullName" to profile.fullName.take(120),
                    "email" to profile.email.take(160),
                    "phone" to profile.phone.take(40),
                    "location" to profile.location.take(120),
                    "linkedinUrl" to profile.linkedinUrl.take(300),
                    "githubUrl" to profile.githubUrl.take(300),
                    "portfolioUrl" to profile.portfolioUrl.take(300),
                    "baseSummary" to profile.baseSummary.take(1200),
                    "targetRoles" to profile.targetRoles.take(20).map { it.take(100) },
                    "experiences" to experiencesMap,
                    "projects" to projectsMap,
                    "skillGroups" to skillsMap,
                    "education" to eduMap,
                    "faqs" to faqMap,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}

class TargetCompanyRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUid: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google.")
        check(uid == expectedUid) { "Active user changed; refusing cross-user access." }
        return uid
    }

    fun observeTargetCompanies(userId: String): Flow<List<TargetCompany>> = flow {
        requireUserId(userId)
        val path = "users/$userId/targetCompanies"
        emitAll(
            db.collection("users").document(userId).collection("targetCompanies")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TargetCompany::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.companyName.lowercase() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun seedDefaultCompaniesIfEmpty(userId: String): Result<Unit> {
        val path = "users/$userId/targetCompanies"
        return try {
            val uid = requireUserId(userId)
            val col = db.collection("users").document(uid).collection("targetCompanies")
            val existing = col.limit(1).get().await()
            if (existing.isEmpty) {
                val defaults = CuratedBoards.presets.take(3)
                for (preset in defaults) {
                    val docId = "${preset.provider.name.lowercase()}_${preset.boardSlug.replace(Regex("[^a-zA-Z0-9_-]"), "_")}"
                    col.document(docId).set(
                        mapOf(
                            "userId" to uid,
                            "companyName" to preset.companyName,
                            "boardSlug" to preset.boardSlug,
                            "provider" to preset.provider.name,
                            "enabled" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addTargetCompany(
        userId: String,
        companyName: String,
        boardSlug: String,
        provider: AtsProvider
    ): Result<Unit> {
        val safeName = companyName.trim().take(100)
        val safeSlug = boardSlug.trim().lowercase().take(100)
        if (safeName.isBlank() || safeSlug.isBlank()) {
            return Result.failure(IllegalArgumentException("Company name and board slug are required."))
        }
        val docId = "${provider.name.lowercase()}_${safeSlug.replace(Regex("[^a-zA-Z0-9_-]"), "_")}".take(120)
        val docPath = "users/$userId/targetCompanies/$docId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).collection("targetCompanies").document(docId).set(
                mapOf(
                    "userId" to uid,
                    "companyName" to safeName,
                    "boardSlug" to safeSlug,
                    "provider" to provider.name,
                    "enabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleCompanyEnabled(userId: String, companyId: String, enabled: Boolean): Result<Unit> {
        val docPath = "users/$userId/targetCompanies/$companyId"
        return try {
            val uid = requireUserId(userId)
            require(companyId.isNotBlank()) { "Company ID must not be blank" }
            db.collection("users").document(uid).collection("targetCompanies").document(companyId)
                .update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTargetCompany(userId: String, companyId: String): Result<Unit> {
        val docPath = "users/$userId/targetCompanies/$companyId"
        return try {
            val uid = requireUserId(userId)
            require(companyId.isNotBlank()) { "Company ID must not be blank" }
            db.collection("users").document(uid).collection("targetCompanies").document(companyId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}

class ApplicationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUid: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google.")
        check(uid == expectedUid) { "Active user changed; refusing cross-user access." }
        return uid
    }

    fun observeApplications(userId: String): Flow<List<JobApplication>> = flow {
        requireUserId(userId)
        val path = "users/$userId/applications"
        emitAll(
            db.collection("users").document(userId).collection("applications")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        JobApplication::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createApplication(userId: String, app: JobApplication): Result<String> {
        var docPath = "users/$userId/applications"
        return try {
            val uid = requireUserId(userId)
            val colRef = db.collection("users").document(uid).collection("applications")
            val docRef = colRef.document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "companyName" to app.companyName.trim().ifBlank { "Target Company" }.take(140),
                "roleTitle" to app.roleTitle.trim().ifBlank { "Target Role" }.take(180),
                "jobUrl" to app.jobUrl.take(1000),
                "sourceBoard" to app.sourceBoard.take(80),
                "jdText" to app.jdText.take(25000),
                "status" to app.applicationStatus.name,
                "fitScore" to app.fitScoreInt.toLong(),
                "matchedKeywords" to app.matchedKeywords.take(40).map { it.take(100) },
                "missingRequirements" to app.missingRequirements.take(30).map { it.take(200) },
                "tailoredSummary" to app.tailoredSummary.take(1500),
                "tailoredSkillGroups" to serializeSkillGroups(app.tailoredSkillGroups),
                "tailoredExperience" to serializeExperience(app.tailoredExperience),
                "tailoredProjects" to serializeProjects(app.tailoredProjects),
                "coverLetter" to app.coverLetter.take(6000),
                "verificationPassed" to app.verificationPassed,
                "verificationViolations" to app.verificationViolations.take(20).map { it.take(300) },
                "notes" to app.notes.take(4000),
                "appliedAt" to if (app.applicationStatus == ApplicationStatus.APPLIED) FieldValue.serverTimestamp() else null,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateApplicationStatus(
        userId: String,
        applicationId: String,
        status: ApplicationStatus,
        notes: String
    ): Result<Unit> {
        val docPath = "users/$userId/applications/$applicationId"
        return try {
            val uid = requireUserId(userId)
            require(applicationId.isNotBlank()) { "Application ID required" }
            val updateMap = mutableMapOf<String, Any>(
                "status" to status.name,
                "notes" to notes.take(4000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (status == ApplicationStatus.APPLIED) {
                updateMap["appliedAt"] = FieldValue.serverTimestamp()
            }
            db.collection("users").document(uid).collection("applications").document(applicationId)
                .update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateApplicationTailoring(userId: String, app: JobApplication): Result<Unit> {
        val docPath = "users/$userId/applications/${app.id}"
        return try {
            val uid = requireUserId(userId)
            require(app.id.isNotBlank()) { "Application ID required" }
            val updateMap = mapOf(
                "tailoredSummary" to app.tailoredSummary.take(1500),
                "tailoredSkillGroups" to serializeSkillGroups(app.tailoredSkillGroups),
                "tailoredExperience" to serializeExperience(app.tailoredExperience),
                "tailoredProjects" to serializeProjects(app.tailoredProjects),
                "coverLetter" to app.coverLetter.take(6000),
                "verificationPassed" to app.verificationPassed,
                "verificationViolations" to app.verificationViolations.take(20),
                "fitScore" to app.fitScoreInt.toLong(),
                "matchedKeywords" to app.matchedKeywords.take(40),
                "missingRequirements" to app.missingRequirements.take(30),
                "status" to app.applicationStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("applications").document(app.id)
                .update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteApplication(userId: String, applicationId: String): Result<Unit> {
        val docPath = "users/$userId/applications/$applicationId"
        return try {
            val uid = requireUserId(userId)
            require(applicationId.isNotBlank()) { "Application ID required" }
            db.collection("users").document(uid).collection("applications").document(applicationId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun serializeSkillGroups(groups: List<SkillGroup>): List<Map<String, Any>> =
        groups.take(15).map { sg ->
            mapOf(
                "category" to sg.category.take(80),
                "items" to sg.items.take(30).map { it.take(80) }
            )
        }

    private fun serializeExperience(exps: List<TailoredExperience>): List<Map<String, Any>> =
        exps.take(15).map { exp ->
            mapOf(
                "company" to exp.company.take(120),
                "role" to exp.role.take(120),
                "location" to exp.location.take(120),
                "startDate" to exp.startDate.take(40),
                "endDate" to exp.endDate.take(40),
                "bullets" to exp.bullets.take(8).map { b ->
                    mapOf(
                        "originalBullet" to b.originalBullet.take(400),
                        "tailoredBullet" to b.tailoredBullet.take(400)
                    )
                }
            )
        }

    private fun serializeProjects(projs: List<ProjectItem>): List<Map<String, Any>> =
        projs.take(15).map { p ->
            mapOf(
                "id" to p.id.take(64),
                "name" to p.name.take(120),
                "url" to p.url.take(300),
                "description" to p.description.take(500)
            )
        }
}
