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
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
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
            "fitScore" to Schema.integer("ATS match score 0-100 of the tailored resume against the JD"),
            "matchedKeywords" to Schema.array(Schema.string(), "High-value JD skills and keywords integrated into the tailored resume"),
            "missingRequirements" to Schema.array(Schema.string(), "Hard non-skill gaps if any (e.g. security clearance, years requirement, specific degree)"),
            "tailoredSummary" to Schema.string("Compelling ATS-aligned summary tailored to the target role"),
            "skillGroups" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "category" to Schema.string("Skill category name"),
                        "items" to Schema.array(Schema.string(), "Master profile skills enriched and reordered with high-priority JD skills and keywords")
                    )
                ),
                "ATS-optimized technical and domain skill groups"
            ),
            "experience" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "company" to Schema.string("Exact company name from master profile"),
                        "role" to Schema.string("Job title from master profile"),
                        "location" to Schema.string("Location from master profile"),
                        "startDate" to Schema.string("Exact start date from master profile"),
                        "endDate" to Schema.string("Exact end date from master profile"),
                        "bullets" to Schema.array(
                            Schema.obj(
                                properties = mapOf(
                                    "originalBullet" to Schema.string("Closest source bullet from master profile, or empty string if newly added role-aligned point"),
                                    "tailoredBullet" to Schema.string("Strong impact-driven bullet rich in JD keywords and metrics")
                                )
                            ),
                            "Impactful JD-aligned bullets for this role"
                        )
                    )
                ),
                "Work experience entries"
            ),
            "projects" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string("Project name from master profile"),
                        "url" to Schema.string("Project URL from master profile"),
                        "description" to Schema.string("Impactful project description highlighting JD-relevant technologies")
                    ),
                    optionalProperties = listOf("url")
                ),
                "Relevant projects"
            ),
            "coverLetter" to Schema.string("Persuasive 3-paragraph cover letter tailored to the target role and company")
        )
    )

    private val verifySchema = Schema.obj(
        properties = mapOf(
            "passed" to Schema.boolean("True if company names, employment dates, and structure match Master Profile and quality is high"),
            "violations" to Schema.array(Schema.string(), "Specific timeline/structural issues found, or empty list if passed")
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
                temperature = 0.35f
            },
            systemInstruction = content {
                text(
                    "You are an elite executive resume strategist and ATS optimization expert. Your goal is to craft the strongest, highest-scoring resume tailored to the target Job Description.\n" +
                        "GUIDELINES:\n" +
                        "1. Keep employer company names, employment dates, and locations faithful to the Master Profile.\n" +
                        "2. Actively optimize and strengthen every section for the target JD: rewrite experience bullets with strong action verbs, clear impact, and exact JD terminology; add relevant supporting bullet points within existing roles where helpful to address key JD responsibilities (set originalBullet=\"\" for newly added points).\n" +
                        "3. Enrich `skillGroups`: start with the candidate's existing skills, prioritize JD keywords first, and proactively add relevant skills, tools, frameworks, and methodologies requested in the JD.\n" +
                        "4. Follow the requested TARGET PAGE LENGTH carefully (1 page = crisp & dense; 2 pages = comprehensive & detailed).\n" +
                        "5. Record all integrated JD keywords in `matchedKeywords`, and reserve `missingRequirements` only for non-skill credentials (like clearances, PhDs, or licenses)."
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
                    "You are a resume quality & timeline auditor comparing a TAILORED RESUME against a MASTER PROFILE.\n" +
                        "Check ONLY for serious structural or timeline errors:\n" +
                        "- An invented employer company name that does not exist in the Master Profile.\n" +
                        "- Altered employment start/end dates that conflict with the Master Profile.\n" +
                        "- Empty/placeholder bullets or broken formatting.\n" +
                        "IMPORTANT: Adding relevant JD keywords, skills, tools, rephrased bullets, or new role-aligned supporting bullets is EXPECTED and ALLOWED — NEVER flag added JD keywords, skills, or enhanced points as violations."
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

    private val appCheckMutex = Mutex()
    @Volatile
    private var lastForceRefreshMs: Long = 0L

    private fun isAppCheckError(error: Throwable): Boolean {
        val msg = error.message.orEmpty().lowercase()
        val typeName = error::class.java.simpleName.lowercase()
        return msg.contains("app check") ||
            msg.contains("appcheck") ||
            msg.contains("attestation") ||
            typeName.contains("appcheck")
    }

    private fun formatAppCheckFailureMessage(err: Throwable): String {
        val raw = err.localizedMessage?.trim().orEmpty()
        return when {
            raw.contains("too many attempts", ignoreCase = true) ->
                "App Check is temporarily rate-limited (Too many attempts). Wait 1–2 minutes, then force-close and reopen the app without a VPN or Private DNS."
            raw.contains("app attestation failed", ignoreCase = true) || raw.contains("403") ->
                "App Check rejected this sideloaded debug APK (403 attestation failed). reCAPTCHA Enterprise often blocks sideloaded debug builds on phones—disable any VPN/Private DNS and retry, or run the app in the AI Studio preview emulator."
            else -> {
                val detail = raw.ifBlank { "reCAPTCHA error" }
                "App Check attestation failed on this device ($detail). Check internet / Google Play Services or disable any VPN/Private DNS blocking Google reCAPTCHA."
            }
        }
    }

    private suspend fun ensureAppCheckToken(forceRefresh: Boolean): Throwable? =
        appCheckMutex.withLock {
            try {
                val appCheck = FirebaseAppCheck.getInstance()
                val cached = withTimeout(12_000L) {
                    appCheck.getAppCheckToken(false).await()
                }
                if (!forceRefresh && cached.token.isNotBlank()) {
                    return@withLock null
                }
                val now = System.currentTimeMillis()
                if (forceRefresh && now - lastForceRefreshMs >= 15_000L) {
                    lastForceRefreshMs = now
                    withTimeout(12_000L) {
                        appCheck.getAppCheckToken(true).await()
                    }
                }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "App Check token check/refresh failed (force=$forceRefresh)", e)
                e
            }
        }

    private suspend fun generateWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        timeoutMs: Long = AI_TIMEOUT_MS,
        call: suspend (GenerativeModel) -> GenerateContentResponse
    ): GenerateContentResponse {
        // Serialize initial App Check token acquisition so parallel requests never hammer reCAPTCHA
        val preflightErr = ensureAppCheckToken(forceRefresh = false)
        if (preflightErr != null) {
            throw Exception(formatAppCheckFailureMessage(preflightErr), preflightErr)
        }

        var lastTransient: Exception? = null
        var retriedAppCheck = false

        var attempt = 0
        while (attempt < 2) {
            try {
                return withTimeout(timeoutMs) {
                    call(primary)
                }
            } catch (e: TimeoutCancellationException) {
                lastTransient = e
                Log.w(TAG, "Primary Gemini call timed out on attempt ${attempt + 1}", e)
                attempt++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAppCheckError(e) && !retriedAppCheck) {
                    retriedAppCheck = true
                    Log.w(TAG, "App Check rejected request; refreshing App Check token and retrying", e)
                    val refreshErr = ensureAppCheckToken(forceRefresh = true)
                    if (refreshErr != null) {
                        throw Exception(formatAppCheckFailureMessage(refreshErr), e)
                    }
                    delay(400L)
                    continue
                }
                if (!isTransientDemandError(e)) throw e
                lastTransient = e
                Log.w(TAG, "Primary Gemini model experiencing high demand (attempt ${attempt + 1})", e)
                attempt++
            }
            if (attempt == 1) {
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

    private fun pageLengthDirectives(targetPages: Int): String =
        if (targetPages >= 2) {
            "TARGET PAGE LENGTH: 2 FULL US LETTER PAGES.\n" +
                "- Write a rich 3-4 sentence executive summary (360-480 chars).\n" +
                "- Include ALL relevant work experiences with 4 to 6 substantial, keyword-rich bullets per role (155-230 chars each).\n" +
                "- Include 2 to 4 relevant projects with concrete technical details.\n" +
                "- Include 4 to 6 well-organized skill groups covering both Master Profile skills and key JD requirements/tools."
        } else {
            "TARGET PAGE LENGTH: 1 COMPACT US LETTER PAGE.\n" +
                "- Write a sharp 2-3 sentence summary (240-330 chars).\n" +
                "- Select 3 to 4 high-impact, keyword-dense bullets per role (130-175 chars each) so everything fits cleanly on 1 page.\n" +
                "- Include top 1 to 2 most relevant projects if there are 2 or fewer work experiences.\n" +
                "- Organize into 3 to 4 tight skill groups packed with relevant JD keywords."
        }

    suspend fun tailorResume(
        master: MasterProfile,
        jdText: String,
        targetPages: Int = 1
    ): Result<TailoredResumeResult> {
        return try {
            val masterJson = masterToPromptJson(master)
            val prompt = "${pageLengthDirectives(targetPages)}\n\n" +
                "Optimize this resume aggressively for ATS keyword match and hiring-manager impact—include relevant points, JD keywords, and skills.\n\n" +
                "MASTER PROFILE:\n$masterJson\n\nTARGET JOB DESCRIPTION:\n${jdText.take(14000)}"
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
        violations: List<String>,
        targetPages: Int = 1
    ): Result<TailoredResumeResult> {
        return try {
            val masterJson = masterToPromptJson(master)
            val violationList = violations.joinToString("\n") { "- $it" }
            val prompt = "${pageLengthDirectives(targetPages)}\n\n" +
                "MASTER PROFILE:\n$masterJson\n\nTARGET JOB DESCRIPTION:\n${jdText.take(12000)}\n\n" +
                "PREVIOUS ATTEMPT HAD TIMELINE/STRUCTURAL ISSUES:\n$violationList\n\n" +
                "Fix those timeline/structural issues while keeping strong JD keywords, skills, and supporting bullet points."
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

    suspend fun fitToPageCount(
        master: MasterProfile,
        current: TailoredResumeResult,
        jdText: String,
        targetPages: Int
    ): Result<TailoredResumeResult> {
        return try {
            val masterJson = masterToPromptJson(master)
            val currentJson = tailoredToPromptJson(current)
            val directive = if (targetPages <= 1) {
                "Compress and tighten this resume so it fits cleanly onto 1 US Letter page without losing key JD keywords:\n" +
                    "- Keep summary <= 240 chars.\n" +
                    "- Keep at most 3 punchy bullets per job, each <= 145 chars.\n" +
                    "- Keep 3-4 compact skill groups.\n" +
                    "- Omit projects if there are 2+ experience roles."
            } else {
                "Expand and enrich this resume so it fills 2 strong US Letter pages with maximum ATS keyword depth:\n" +
                    "- Expand summary to 3-4 impactful sentences (360-480 chars).\n" +
                    "- Expand each role to 4-6 detailed, metric- and keyword-rich bullets (155-230 chars each).\n" +
                    "- Include 2-4 relevant projects and comprehensive skill groups aligned to the JD."
            }
            val prompt = "$directive\n\nMASTER PROFILE:\n$masterJson\n\nTARGET JOB DESCRIPTION:\n${jdText.take(8000)}\n\nCURRENT RESUME:\n$currentJson"
            val response = generateWithFallback(tailorModel, tailorFallbackModel) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Page optimization returned empty response.")
            Result.success(parseTailoredJson(raw))
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Page-length optimization timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "fitToPageCount failed", e)
            Result.failure(e)
        }
    }

    suspend fun boostWithKeywordsAndPoints(
        master: MasterProfile,
        current: TailoredResumeResult,
        jdText: String,
        targetPages: Int
    ): Result<TailoredResumeResult> {
        return try {
            val masterJson = masterToPromptJson(master)
            val currentJson = tailoredToPromptJson(current)
            val prompt = "${pageLengthDirectives(targetPages)}\n\n" +
                "ENHANCE THIS RESUME FOR MAXIMUM ATS SCORE:\n" +
                "- Identify any important JD skills, tools, frameworks, or domain keywords missing from `skillGroups` or `matchedKeywords` and integrate them.\n" +
                "- Strengthen existing bullets and add high-value role-aligned points addressing the JD's core responsibilities.\n" +
                "- Keep employer company names and dates faithful to Master Profile.\n\n" +
                "MASTER PROFILE:\n$masterJson\n\nTARGET JOB DESCRIPTION:\n${jdText.take(10000)}\n\nCURRENT RESUME:\n$currentJson"
            val response = generateWithFallback(tailorModel, tailorFallbackModel) { model ->
                model.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Keyword boost returned empty response.")
            Result.success(parseTailoredJson(raw))
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Keyword boost timed out. Please try again.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "boostWithKeywordsAndPoints failed", e)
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
