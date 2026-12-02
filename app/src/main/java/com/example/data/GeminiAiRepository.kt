package com.example.data

import android.util.Log
import com.example.model.EducationItem
import com.example.model.FaqItem
import com.example.model.MasterProfile
import com.example.model.ProjectItem
import com.example.model.SkillGroup
import com.example.model.TailoredBullet
import com.example.model.TailoredExperience
import com.example.model.WorkExperience
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val TAG = "GeminiAiRepository"
private const val MODEL_PRIMARY = "gemini-3.8-flash"
private const val MODEL_LITE = "gemini-3.5-flash-lite"
private const val AI_TIMEOUT_MS = 60_000L
private const val RETRY_DELAY_MS = 1_200L

data class TailoredResumeResult(
    val companyName: String,
    val roleTitle: String,
    val fitScore: Int,
    val matchedKeywords: List<String>,
    val missingRequirements: List<String>,
    val tailoredSummary: String,
    val tailoredSkillGroups: List<SkillGroup>,
    val tailoredExperience: List<TailoredExperience>,
    val tailoredProjects: List<ProjectItem>,
    val coverLetter: String
)

data class VerificationAuditResult(
    val passed: Boolean,
    val violations: List<String>
)

data class QuickFitScoreResult(
    val score: Int,
    val summary: String
)

class GeminiAiRepository {

    private val tailorSchema = Schema.obj(
        properties = mapOf(
            "companyName" to Schema.string("Target company name extracted from JD"),
            "roleTitle" to Schema.string("Target role title extracted from JD"),
            "fitScore" to Schema.integer("Honest match score 0-100 based strictly on master profile"),
            "matchedKeywords" to Schema.array(Schema.string(), "Matched skills/keywords found in both JD and master profile"),
            "missingRequirements" to Schema.array(Schema.string(), "JD requirements missing from master profile"),
            "tailoredSummary" to Schema.string("2-3 sentence tailored summary under 380 chars grounded strictly in master profile"),
            "skillGroups" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "category" to Schema.string("Skill category name"),
                        "items" to Schema.array(Schema.string(), "Only skills present in master profile, reordered by JD relevance")
                    )
                ),
                "Technical skill groups"
            ),
            "experience" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "company" to Schema.string("Exact company name from master profile"),
                        "role" to Schema.string("Exact job title from master profile"),
                        "location" to Schema.string("Exact location from master profile"),
                        "startDate" to Schema.string("Exact start date from master profile"),
                        "endDate" to Schema.string("Exact end date from master profile"),
                        "bullets" to Schema.array(
                            Schema.obj(
                                properties = mapOf(
                                    "originalBullet" to Schema.string("Exact original bullet text selected from master profile"),
                                    "tailoredBullet" to Schema.string("Edited concise bullet (<175 chars) preserving exact facts and metrics")
                                )
                            ),
                            "3 to 4 most relevant bullets for this role"
                        )
                    )
                ),
                "Selected experience entries"
            ),
            "projects" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string("Project name from master profile"),
                        "url" to Schema.string("Project URL from master profile"),
                        "description" to Schema.string("Concise project description grounded in master profile")
                    ),
                    optionalProperties = listOf("url")
                ),
                "Relevant projects from master profile"
            ),
            "coverLetter" to Schema.string("Concise 3-paragraph cover letter grounded strictly in real master profile achievements")
        )
    )

    private val verifySchema = Schema.obj(
        properties = mapOf(
            "passed" to Schema.boolean("True only if zero fabricated skills, altered metrics, or changed job titles/dates exist"),
            "violations" to Schema.array(Schema.string(), "Specific factual violations found, or empty list if passed")
        )
    )

    private val fitScoreSchema = Schema.obj(
        properties = mapOf(
            "score" to Schema.integer("Realistic fit score 0-100"),
            "summary" to Schema.string("One concise sentence explaining fit and key gap")
        )
    )

    private val parseProfileSchema = Schema.obj(
        properties = mapOf(
            "fullName" to Schema.string(),
            "email" to Schema.string(),
            "phone" to Schema.string(),
            "location" to Schema.string(),
            "linkedinUrl" to Schema.string(),
            "githubUrl" to Schema.string(),
            "portfolioUrl" to Schema.string(),
            "baseSummary" to Schema.string(),
            "targetRoles" to Schema.array(Schema.string()),
            "experiences" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "company" to Schema.string(),
                        "role" to Schema.string(),
                        "location" to Schema.string(),
                        "startDate" to Schema.string(),
                        "endDate" to Schema.string(),
                        "bullets" to Schema.array(Schema.string())
                    )
                )
            ),
            "projects" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(),
                        "url" to Schema.string(),
                        "description" to Schema.string()
                    )
                )
            ),
            "skillGroups" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "category" to Schema.string(),
                        "items" to Schema.array(Schema.string())
                    )
                )
            ),
            "education" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "institution" to Schema.string(),
                        "degree" to Schema.string(),
                        "dates" to Schema.string(),
                        "details" to Schema.string()
                    )
                )
            )
        )
    )

    private fun buildTailorModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = tailorSchema
                temperature = 0.2f
            },
            systemInstruction = content {
                text(
                    "You are an expert technical resume editor. Tailor the candidate's Master Profile to the target Job Description.\n" +
                        "STRICT RULES:\n" +
                        "1. NEVER invent skills, tools, numbers, metrics, employers, job titles, or dates.\n" +
                        "2. Only select facts from the Master Profile. In `originalBullet`, quote the exact source bullet; in `tailoredBullet`, mirror JD terminology concisely (<175 chars) without altering facts or numbers.\n" +
                        "3. Select 3 to 4 most relevant bullets per role so the resume fits cleanly on 1 US Letter page.\n" +
                        "4. Reorder skill groups and items by JD relevance, using ONLY skills present in the Master Profile.\n" +
                        "5. Be realistic in `fitScore` and transparent in `missingRequirements`."
                )
            }
        )

    private fun buildVerifierModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = verifySchema
                temperature = 0.0f
            },
            systemInstruction = content {
                text(
                    "You are a strict compliance auditor comparing a TAILORED RESUME against a MASTER PROFILE.\n" +
                        "Flag ANY violation:\n" +
                        "- A skill or technology listed in skillGroups or bullets that is NOT supported by the Master Profile.\n" +
                        "- Any altered or invented number, percentage, latency, or scale metric.\n" +
                        "- Any change to company names, job titles, or employment dates.\n" +
                        "Minor wording adjustments that preserve exact factual meaning are allowed. Set passed=true only when zero fabrications exist."
                )
            }
        )

    private fun buildFitScorerModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = fitScoreSchema
                temperature = 0.1f
            }
        )

    private fun buildProfileParserModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = parseProfileSchema
                temperature = 0.1f
            }
        )

    private val tailorModel by lazy { buildTailorModel(MODEL_PRIMARY) }
    private val tailorFallbackModel by lazy { buildTailorModel(MODEL_LITE) }

    private val verifierModel by lazy { buildVerifierModel(MODEL_PRIMARY) }
    private val verifierFallbackModel by lazy { buildVerifierModel(MODEL_LITE) }

    private val fitScorerModel by lazy { buildFitScorerModel(MODEL_LITE) }
    private val fitScorerFallbackModel by lazy { buildFitScorerModel(MODEL_PRIMARY) }

    private val profileParserModel by lazy { buildProfileParserModel(MODEL_PRIMARY) }
    private val profileParserFallbackModel by lazy { buildProfileParserModel(MODEL_LITE) }

    private fun isTransientDemandError(error: Throwable): Boolean {
        val typeName = error::class.java.simpleName.lowercase()
        val msg = error.message.orEmpty().lowercase()
        return typeName.contains("serviceunavailable") ||
            typeName.contains("quotaexceeded") ||
            msg.contains("high demand") ||
            msg.contains("overloaded") ||
            msg.contains("temporarily unavailable") ||
            msg.contains("resource exhausted") ||
            msg.contains("try again later") ||
            msg.contains("503") ||
            msg.contains("429")
    }

    private suspend fun generateWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        timeoutMs: Long = AI_TIMEOUT_MS,
        call: suspend (GenerativeModel) -> GenerateContentResponse
    ): GenerateContentResponse {
        var lastTransient: Exception? = null
        repeat(2) { attempt ->
            try {
                return withTimeout(timeoutMs) {
                    call(primary)
                }
            } catch (e: TimeoutCancellationException) {
                lastTransient = e
                Log.w(TAG, "Primary Gemini call timed out on attempt ${attempt + 1}", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientDemandError(e)) throw e
                lastTransient = e
                Log.w(TAG, "Primary Gemini model experiencing high demand (attempt ${attempt + 1})", e)
            }
            if (attempt == 0) {
                delay(RETRY_DELAY_MS)
            }
        }

        Log.i(TAG, "Falling back to secondary Gemini model after transient primary error", lastTransient)
        return try {
            withTimeout(timeoutMs) {
                call(fallback)
            }
        } catch (e: TimeoutCancellationException) {
            throw Exception("Gemini timed out while processing your request. Please try again.", e)
        }
    }

    suspend fun tailorResume(master: MasterProfile, jdText: String): Result<TailoredResumeResult> {
        return try {
            val masterJson = masterToPromptJson(master)
            val prompt = "MASTER PROFILE:\n$masterJson\n\nTARGET JOB DESCRIPTION:\n${jdText.take(14000)}"
            val response = generateWithFallback(tailorModel, tailorFallbackModel) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Gemini returned an empty tailoring response.")
            Result.success(parseTailoredJson(raw))
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Resume tailoring timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "tailorResume failed", e)
            Result.failure(e)
        }
    }

    suspend fun verifyTailoredResume(
        master: MasterProfile,
        tailored: TailoredResumeResult
    ): Result<VerificationAuditResult> {
        return try {
            val masterJson = masterToPromptJson(master)
            val tailoredJson = tailoredToPromptJson(tailored)
            val prompt = "MASTER PROFILE:\n$masterJson\n\nTAILORED OUTPUT:\n$tailoredJson"
            val response = generateWithFallback(verifierModel, verifierFallbackModel) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Verifier returned empty response.")
            val obj = JSONObject(raw)
            val passed = obj.optBoolean("passed", false)
            val violations = jsonArrayToStrings(obj.optJSONArray("violations"))
            Result.success(VerificationAuditResult(passed = passed && violations.isEmpty(), violations = violations))
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Resume verification timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "verifyTailoredResume failed", e)
            Result.failure(e)
        }
    }

    suspend fun repairTailoredResume(
        master: MasterProfile,
        jdText: String,
        violations: List<String>
    ): Result<TailoredResumeResult> {
        return try {
            val masterJson = masterToPromptJson(master)
            val violationList = violations.joinToString("\n") { "- $it" }
            val prompt = "MASTER PROFILE:\n$masterJson\n\nTARGET JOB DESCRIPTION:\n${jdText.take(12000)}\n\n" +
                "PREVIOUS ATTEMPT HAD FACTUAL VIOLATIONS:\n$violationList\n\n" +
                "Fix ALL violations strictly using only facts, skills, and metrics from MASTER PROFILE."
            val response = generateWithFallback(tailorModel, tailorFallbackModel) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Repair returned empty response.")
            Result.success(parseTailoredJson(raw))
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Resume repair timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "repairTailoredResume failed", e)
            Result.failure(e)
        }
    }

    suspend fun trimToOnePage(
        master: MasterProfile,
        current: TailoredResumeResult
    ): Result<TailoredResumeResult> {
        return try {
            val masterJson = masterToPromptJson(master)
            val currentJson = tailoredToPromptJson(current)
            val prompt = "MASTER PROFILE:\n$masterJson\n\nCURRENT TAILORED RESUME (OVERFLOWED TO 2 PAGES):\n$currentJson\n\n" +
                "Compress this resume so it fits comfortably on 1 US Letter page:\n" +
                "- Keep summary <= 240 chars.\n" +
                "- Keep at most 3 bullets per job, each <= 145 chars.\n" +
                "- Keep at most 3 skill groups or condense items.\n" +
                "- Omit projects if there are 2+ experience roles.\n" +
                "- Preserve ALL facts strictly from MASTER PROFILE."
            val response = generateWithFallback(tailorModel, tailorFallbackModel) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Trim returned empty response.")
            Result.success(parseTailoredJson(raw))
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("One-page optimization timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "trimToOnePage failed", e)
            Result.failure(e)
        }
    }

    suspend fun scoreJobFit(
        master: MasterProfile,
        jobTitle: String,
        company: String,
        jdSnippet: String
    ): Result<QuickFitScoreResult> {
        return try {
            val masterSummary = JSONObject().apply {
                put("baseSummary", master.baseSummary)
                put("targetRoles", JSONArray(master.targetRoles))
                put("skills", JSONArray(master.skillGroups.flatMap { it.items }))
                put("roles", JSONArray(master.experiences.map { "${it.role} at ${it.company}" }))
            }.toString()
            val prompt = "Score candidate fit (0-100) for '$jobTitle' at '$company' and give 1 concise reason.\n" +
                "CANDIDATE:\n$masterSummary\n\nJOB DESCRIPTION:\n${jdSnippet.take(4000)}"
            val response = generateWithFallback(
                primary = fitScorerModel,
                fallback = fitScorerFallbackModel,
                timeoutMs = 45_000L
            ) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Fit scorer returned empty response.")
            val obj = JSONObject(raw)
            Result.success(
                QuickFitScoreResult(
                    score = obj.optInt("score", 50).coerceIn(0, 100),
                    summary = obj.optString("summary", "Fit evaluated against your Master Profile.")
                )
            )
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Fit scoring timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "scoreJobFit failed", e)
            Result.failure(e)
        }
    }

    suspend fun parseMasterProfileFromText(
        rawResumeText: String,
        userId: String,
        fallbackEmail: String,
        existingFaqs: List<FaqItem>
    ): Result<MasterProfile> {
        return try {
            val prompt = "Extract structured Master Resume data from the raw resume text below. " +
                "Use empty string for missing contact fields rather than inventing anything.\n\n$rawResumeText"
            val response = generateWithFallback(profileParserModel, profileParserFallbackModel) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Resume parser returned empty response.")
            Result.success(parseMasterProfileJson(raw, userId, fallbackEmail, existingFaqs))
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Resume parsing timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "parseMasterProfileFromText failed", e)
            Result.failure(e)
        }
    }

    suspend fun parseMasterProfileFromPdf(
        pdfBytes: ByteArray,
        userId: String,
        fallbackEmail: String,
        existingFaqs: List<FaqItem>
    ): Result<MasterProfile> {
        return try {
            val prompt = content {
                inlineData(pdfBytes, "application/pdf")
                text(
                    "Extract structured Master Resume data from this PDF resume. " +
                        "Preserve all experience roles, dates, achievement bullets, projects, skills, and education accurately. " +
                        "Use empty string for missing contact fields rather than inventing anything."
                )
            }
            val response = generateWithFallback(profileParserModel, profileParserFallbackModel) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("PDF resume parser returned empty response.")
            Result.success(parseMasterProfileJson(raw, userId, fallbackEmail, existingFaqs))
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("PDF resume parsing timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "parseMasterProfileFromPdf failed", e)
            Result.failure(e)
        }
    }

    private fun parseMasterProfileJson(
        raw: String,
        userId: String,
        fallbackEmail: String,
        existingFaqs: List<FaqItem>
    ): MasterProfile {
        val obj = JSONObject(raw)

        val exps = mutableListOf<WorkExperience>()
        val expArr = obj.optJSONArray("experiences") ?: JSONArray()
        for (i in 0 until expArr.length()) {
            val eObj = expArr.optJSONObject(i) ?: continue
            exps.add(
                WorkExperience(
                    id = "exp_${UUID.randomUUID().toString().take(8)}",
                    company = eObj.optString("company"),
                    role = eObj.optString("role"),
                    location = eObj.optString("location"),
                    startDate = eObj.optString("startDate"),
                    endDate = eObj.optString("endDate"),
                    bullets = jsonArrayToStrings(eObj.optJSONArray("bullets"))
                )
            )
        }

        val projs = mutableListOf<ProjectItem>()
        val projArr = obj.optJSONArray("projects") ?: JSONArray()
        for (i in 0 until projArr.length()) {
            val pObj = projArr.optJSONObject(i) ?: continue
            projs.add(
                ProjectItem(
                    id = "proj_${UUID.randomUUID().toString().take(8)}",
                    name = pObj.optString("name"),
                    url = pObj.optString("url"),
                    description = pObj.optString("description")
                )
            )
        }

        val skills = mutableListOf<SkillGroup>()
        val skillArr = obj.optJSONArray("skillGroups") ?: JSONArray()
        for (i in 0 until skillArr.length()) {
            val sObj = skillArr.optJSONObject(i) ?: continue
            skills.add(
                SkillGroup(
                    category = sObj.optString("category"),
                    items = jsonArrayToStrings(sObj.optJSONArray("items"))
                )
            )
        }

        val edus = mutableListOf<EducationItem>()
        val eduArr = obj.optJSONArray("education") ?: JSONArray()
        for (i in 0 until eduArr.length()) {
            val edObj = eduArr.optJSONObject(i) ?: continue
            edus.add(
                EducationItem(
                    id = "edu_${UUID.randomUUID().toString().take(8)}",
                    institution = edObj.optString("institution"),
                    degree = edObj.optString("degree"),
                    dates = edObj.optString("dates"),
                    details = edObj.optString("details")
                )
            )
        }

        return MasterProfile(
            userId = userId,
            fullName = obj.optString("fullName"),
            email = obj.optString("email").ifBlank { fallbackEmail },
            phone = obj.optString("phone"),
            location = obj.optString("location"),
            linkedinUrl = obj.optString("linkedinUrl"),
            githubUrl = obj.optString("githubUrl"),
            portfolioUrl = obj.optString("portfolioUrl"),
            baseSummary = obj.optString("baseSummary"),
            targetRoles = jsonArrayToStrings(obj.optJSONArray("targetRoles")),
            experiences = exps,
            projects = projs,
            skillGroups = skills,
            education = edus,
            faqs = existingFaqs
        )
    }

    private fun parseTailoredJson(raw: String): TailoredResumeResult {
        val obj = JSONObject(raw)

        val skillGroups = mutableListOf<SkillGroup>()
        val sgArr = obj.optJSONArray("skillGroups") ?: JSONArray()
        for (i in 0 until sgArr.length()) {
            val g = sgArr.optJSONObject(i) ?: continue
            skillGroups.add(
                SkillGroup(
                    category = g.optString("category"),
                    items = jsonArrayToStrings(g.optJSONArray("items"))
                )
            )
        }

        val experiences = mutableListOf<TailoredExperience>()
        val expArr = obj.optJSONArray("experience") ?: JSONArray()
        for (i in 0 until expArr.length()) {
            val e = expArr.optJSONObject(i) ?: continue
            val bullets = mutableListOf<TailoredBullet>()
            val bArr = e.optJSONArray("bullets") ?: JSONArray()
            for (j in 0 until bArr.length()) {
                val b = bArr.optJSONObject(j) ?: continue
                bullets.add(
                    TailoredBullet(
                        originalBullet = b.optString("originalBullet"),
                        tailoredBullet = b.optString("tailoredBullet")
                    )
                )
            }
            experiences.add(
                TailoredExperience(
                    company = e.optString("company"),
                    role = e.optString("role"),
                    location = e.optString("location"),
                    startDate = e.optString("startDate"),
                    endDate = e.optString("endDate"),
                    bullets = bullets
                )
            )
        }

        val projects = mutableListOf<ProjectItem>()
        val projArr = obj.optJSONArray("projects") ?: JSONArray()
        for (i in 0 until projArr.length()) {
            val p = projArr.optJSONObject(i) ?: continue
            projects.add(
                ProjectItem(
                    id = "proj_$i",
                    name = p.optString("name"),
                    url = p.optString("url"),
                    description = p.optString("description")
                )
            )
        }

        return TailoredResumeResult(
            companyName = obj.optString("companyName").ifBlank { "Target Company" },
            roleTitle = obj.optString("roleTitle").ifBlank { "Target Role" },
            fitScore = obj.optInt("fitScore", 70).coerceIn(0, 100),
            matchedKeywords = jsonArrayToStrings(obj.optJSONArray("matchedKeywords")),
            missingRequirements = jsonArrayToStrings(obj.optJSONArray("missingRequirements")),
            tailoredSummary = obj.optString("tailoredSummary"),
            tailoredSkillGroups = skillGroups,
            tailoredExperience = experiences,
            tailoredProjects = projects,
            coverLetter = obj.optString("coverLetter")
        )
    }

    private fun masterToPromptJson(master: MasterProfile): String {
        return JSONObject().apply {
            put("baseSummary", master.baseSummary)
            put("targetRoles", JSONArray(master.targetRoles))
            put("experiences", JSONArray(master.experiences.map { exp ->
                JSONObject().apply {
                    put("company", exp.company)
                    put("role", exp.role)
                    put("location", exp.location)
                    put("startDate", exp.startDate)
                    put("endDate", exp.endDate)
                    put("bullets", JSONArray(exp.bullets))
                }
            }))
            put("projects", JSONArray(master.projects.map { proj ->
                JSONObject().apply {
                    put("name", proj.name)
                    put("url", proj.url)
                    put("description", proj.description)
                }
            }))
            put("skillGroups", JSONArray(master.skillGroups.map { sg ->
                JSONObject().apply {
                    put("category", sg.category)
                    put("items", JSONArray(sg.items))
                }
            }))
            put("education", JSONArray(master.education.map { ed ->
                JSONObject().apply {
                    put("institution", ed.institution)
                    put("degree", ed.degree)
                    put("dates", ed.dates)
                    put("details", ed.details)
                }
            }))
        }.toString(2)
    }

    private fun tailoredToPromptJson(tailored: TailoredResumeResult): String {
        return JSONObject().apply {
            put("summary", tailored.tailoredSummary)
            put("skillGroups", JSONArray(tailored.tailoredSkillGroups.map { sg ->
                JSONObject().apply {
                    put("category", sg.category)
                    put("items", JSONArray(sg.items))
                }
            }))
            put("experience", JSONArray(tailored.tailoredExperience.map { exp ->
                JSONObject().apply {
                    put("company", exp.company)
                    put("role", exp.role)
                    put("location", exp.location)
                    put("startDate", exp.startDate)
                    put("endDate", exp.endDate)
                    put("bullets", JSONArray(exp.bullets.map { it.tailoredBullet }))
                }
            }))
            put("projects", JSONArray(tailored.tailoredProjects.map { p ->
                JSONObject().apply {
                    put("name", p.name)
                    put("description", p.description)
                }
            }))
        }.toString(2)
    }

    private fun jsonArrayToStrings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val s = array.optString(i).trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }
}
