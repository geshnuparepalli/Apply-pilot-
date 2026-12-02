package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ThemeStyle(val label: String, val subtitle: String) {
    EDITORIAL("Editorial Studio", "Warm archival paper & vermilion ink"),
    SLATE_DARK("Executive Slate", "Midnight slate & electric teal"),
    DYNAMIC("Material You", "Dynamic Android system palette")
}

enum class AiAuthMode(val label: String, val subtitle: String) {
    PERSONAL_KEY("Personal Gemini Key", "Using your in-app Gemini API key (saved locally on device)"),
    BUILD_SECRET("Build Secret Key", "Using GEMINI_API_KEY configured via Secrets"),
    FIREBASE_AI_LOGIC("Firebase App Check", "Using Firebase AI Logic (works in attested/emulator builds)")
}

enum class AtsProvider(val label: String, val isCompanyBoard: Boolean = true, val isRemoteBoard: Boolean = false) {
    GREENHOUSE("Greenhouse", isCompanyBoard = true),
    LEVER("Lever", isCompanyBoard = true),
    ASHBY("Ashby", isCompanyBoard = true),
    LINKEDIN("LinkedIn", isCompanyBoard = false),
    INDEED("Indeed", isCompanyBoard = false),
    NAUKRI("Naukri", isCompanyBoard = false),
    REMOTIVE("Remotive", isCompanyBoard = false, isRemoteBoard = true),
    ARBEITNOW("Arbeitnow", isCompanyBoard = false, isRemoteBoard = true);

    companion object {
        fun fromRaw(raw: String?): AtsProvider =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GREENHOUSE
    }
}

enum class TargetCountry(
    val label: String,
    val code: String,
    val searchLocation: String,
    val indeedHost: String
) {
    WORLDWIDE("Worldwide (Any)", "ALL", "", "www.indeed.com"),
    UNITED_STATES("United States", "US", "United States", "www.indeed.com"),
    UNITED_KINGDOM("United Kingdom", "UK", "United Kingdom", "uk.indeed.com"),
    CANADA("Canada", "CA", "Canada", "ca.indeed.com"),
    INDIA("India", "IN", "India", "in.indeed.com"),
    GERMANY("Germany", "DE", "Germany", "de.indeed.com"),
    IRELAND("Ireland", "IE", "Ireland", "ie.indeed.com"),
    NETHERLANDS("Netherlands", "NL", "Netherlands", "nl.indeed.com"),
    FRANCE("France", "FR", "France", "fr.indeed.com"),
    AUSTRALIA("Australia", "AU", "Australia", "au.indeed.com"),
    SINGAPORE("Singapore", "SG", "Singapore", "sg.indeed.com"),
    UAE("United Arab Emirates", "AE", "United Arab Emirates", "ae.indeed.com"),
    SWITZERLAND("Switzerland", "CH", "Switzerland", "ch.indeed.com"),
    SWEDEN("Sweden", "SE", "Sweden", "se.indeed.com"),
    SPAIN("Spain", "ES", "Spain", "es.indeed.com"),
    POLAND("Poland", "PL", "Poland", "pl.indeed.com"),
    JAPAN("Japan", "JP", "Japan", "jp.indeed.com"),
    BRAZIL("Brazil", "BR", "Brazil", "br.indeed.com");

    companion object {
        fun fromCode(code: String?): TargetCountry =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) || it.name.equals(code, ignoreCase = true) }
                ?: WORLDWIDE
    }
}

enum class ApplicationStatus(val label: String) {
    QUEUED("Queued"),
    TAILORED("Tailored"),
    APPLIED("Applied"),
    INTERVIEW("Interview"),
    OFFER("Offer"),
    REJECTED("Rejected");

    companion object {
        fun fromRaw(raw: String?): ApplicationStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TAILORED
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class WorkExperience(
    val id: String = "",
    val company: String = "",
    val role: String = "",
    val location: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val bullets: List<String> = emptyList()
)

@Keep
@IgnoreExtraProperties
data class ProjectItem(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    val description: String = ""
)

@Keep
@IgnoreExtraProperties
data class SkillGroup(
    val category: String = "",
    val items: List<String> = emptyList()
)

@Keep
@IgnoreExtraProperties
data class EducationItem(
    val id: String = "",
    val institution: String = "",
    val degree: String = "",
    val dates: String = "",
    val details: String = ""
)

@Keep
@IgnoreExtraProperties
data class FaqItem(
    val id: String = "",
    val question: String = "",
    val answer: String = ""
)

@Keep
@IgnoreExtraProperties
data class MasterProfile(
    val userId: String = "",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val location: String = "",
    val linkedinUrl: String = "",
    val githubUrl: String = "",
    val portfolioUrl: String = "",
    val baseSummary: String = "",
    val targetRoles: List<String> = emptyList(),
    val experiences: List<WorkExperience> = emptyList(),
    val projects: List<ProjectItem> = emptyList(),
    val skillGroups: List<SkillGroup> = emptyList(),
    val education: List<EducationItem> = emptyList(),
    val faqs: List<FaqItem> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isSubstantial: Boolean
        get() = fullName.isNotBlank() && (experiences.isNotEmpty() || skillGroups.isNotEmpty())
}

@Keep
@IgnoreExtraProperties
data class TargetCompany(
    @DocumentId val id: String = "",
    val userId: String = "",
    val companyName: String = "",
    val boardSlug: String = "",
    val provider: String = AtsProvider.GREENHOUSE.name,
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val atsProvider: AtsProvider
        get() = AtsProvider.fromRaw(provider)
}

@Keep
@IgnoreExtraProperties
data class TailoredBullet(
    val originalBullet: String = "",
    val tailoredBullet: String = ""
)

@Keep
@IgnoreExtraProperties
data class TailoredExperience(
    val company: String = "",
    val role: String = "",
    val location: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val bullets: List<TailoredBullet> = emptyList()
)

@Keep
@IgnoreExtraProperties
data class JobApplication(
    @DocumentId val id: String = "",
    val userId: String = "",
    val companyName: String = "",
    val roleTitle: String = "",
    val jobUrl: String = "",
    val sourceBoard: String = "",
    val jdText: String = "",
    val status: String = ApplicationStatus.TAILORED.name,
    val fitScore: Long = 0L,
    val matchedKeywords: List<String> = emptyList(),
    val missingRequirements: List<String> = emptyList(),
    val tailoredSummary: String = "",
    val tailoredSkillGroups: List<SkillGroup> = emptyList(),
    val tailoredExperience: List<TailoredExperience> = emptyList(),
    val tailoredProjects: List<ProjectItem> = emptyList(),
    val coverLetter: String = "",
    val verificationPassed: Boolean = true,
    val verificationViolations: List<String> = emptyList(),
    val notes: String = "",
    val appliedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val applicationStatus: ApplicationStatus
        get() = ApplicationStatus.fromRaw(status)

    val fitScoreInt: Int
        get() = fitScore.toInt().coerceIn(0, 100)
}

data class DiscoveredJob(
    val externalId: String,
    val companyName: String,
    val boardSlug: String,
    val provider: AtsProvider,
    val title: String,
    val location: String,
    val department: String,
    val url: String,
    val descriptionText: String,
    val fitScore: Int? = null,
    val fitSummary: String? = null,
    val isScoring: Boolean = false,
    val needsFullDescription: Boolean = false
)

data class PresetCompany(
    val companyName: String,
    val boardSlug: String,
    val provider: AtsProvider
)

object CuratedBoards {
    val presets = listOf(
        PresetCompany("Stripe", "stripe", AtsProvider.GREENHOUSE),
        PresetCompany("Figma", "figma", AtsProvider.GREENHOUSE),
        PresetCompany("Discord", "discord", AtsProvider.GREENHOUSE),
        PresetCompany("Vercel", "vercel", AtsProvider.GREENHOUSE),
        PresetCompany("Anthropic", "anthropic", AtsProvider.GREENHOUSE),
        PresetCompany("Linear", "linear", AtsProvider.ASHBY),
        PresetCompany("Notion", "notion", AtsProvider.ASHBY),
        PresetCompany("Ramp", "ramp", AtsProvider.ASHBY)
    )
}

object StarterProfileFactory {
    fun sampleProfile(userId: String, userEmail: String, userName: String): MasterProfile {
        return MasterProfile(
            userId = userId,
            fullName = userName.ifBlank { "Alex Mercer" },
            email = userEmail.ifBlank { "alex.mercer@example.com" },
            phone = "+1 (415) 555-0194",
            location = "San Francisco, CA",
            linkedinUrl = "https://linkedin.com/in/alexmercer",
            githubUrl = "https://github.com/alexmercer",
            portfolioUrl = "https://alexmercer.dev",
            baseSummary = "Senior Software Engineer with 6+ years building high-throughput Android, Kotlin, and distributed backend systems.",
            targetRoles = listOf("Senior Android Engineer", "Staff Software Engineer", "Backend Platform Engineer"),
            experiences = listOf(
                WorkExperience(
                    id = "exp_finstream",
                    company = "FinStream",
                    role = "Senior Software Engineer",
                    location = "San Francisco, CA",
                    startDate = "Mar 2023",
                    endDate = "Present",
                    bullets = listOf(
                        "Architected an event-driven payment reconciliation pipeline in Kotlin and Kafka processing 1.2M daily transactions with 99.99% reliability.",
                        "Reduced p99 API latency by 42% (from 310ms to 180ms) by refactoring PostgreSQL query plans and introducing Redis read-through caching.",
                        "Built offline-first Jetpack Compose mobile workflows synced with Firestore, cutting support tickets for dropped sessions by 55%.",
                        "Led migration of 14 microservices to Kubernetes using Terraform and Helm, reducing monthly cloud compute spend by 28%.",
                        "Mentored 4 engineers through weekly architecture reviews and standardized OpenTelemetry distributed tracing."
                    )
                ),
                WorkExperience(
                    id = "exp_datapulse",
                    company = "DataPulse Systems",
                    role = "Software Engineer",
                    location = "Seattle, WA",
                    startDate = "Jul 2020",
                    endDate = "Feb 2023",
                    bullets = listOf(
                        "Developed REST and GraphQL services in Kotlin, Python (FastAPI), and Go serving 40K+ active B2B users.",
                        "Designed asynchronous document ingestion workers using RabbitMQ, improving processing throughput by 3.5x.",
                        "Implemented OAuth2/OIDC SSO and fine-grained RBAC authorization for enterprise accounts.",
                        "Maintained 90%+ automated unit and integration test coverage across CI/CD pipelines."
                    )
                )
            ),
            projects = listOf(
                ProjectItem(
                    id = "proj_drift",
                    name = "pg-drift-guard",
                    url = "https://github.com/alexmercer/pg-drift-guard",
                    description = "Open-source CLI tool in Kotlin and Go that detects schema drift between ORM models and live PostgreSQL databases in CI."
                )
            ),
            skillGroups = listOf(
                SkillGroup("Languages", listOf("Kotlin", "Python", "Go", "SQL", "TypeScript")),
                SkillGroup("Mobile & Frameworks", listOf("Jetpack Compose", "Coroutines", "Retrofit", "FastAPI", "gRPC")),
                SkillGroup("Data & Messaging", listOf("PostgreSQL", "Firestore", "Redis", "Apache Kafka", "RabbitMQ")),
                SkillGroup("Cloud & DevOps", listOf("AWS", "Kubernetes", "Terraform", "Docker", "GitHub Actions", "OpenTelemetry"))
            ),
            education = listOf(
                EducationItem(
                    id = "edu_bs",
                    institution = "University of Washington",
                    degree = "B.S. in Computer Science",
                    dates = "2016 - 2019",
                    details = "Magna Cum Laude"
                )
            ),
            faqs = listOf(
                FaqItem("faq_auth", "Work Authorization", "Authorized to work without sponsorship"),
                FaqItem("faq_notice", "Notice Period", "2 weeks"),
                FaqItem("faq_salary", "Compensation Target", "$175,000 - $205,000 base"),
                FaqItem("faq_why", "Why This Role", "Excited to combine product-focused mobile/platform engineering with high-reliability distributed systems.")
            )
        )
    }
}
