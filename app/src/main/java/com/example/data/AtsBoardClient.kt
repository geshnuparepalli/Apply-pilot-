package com.example.data

import android.util.Base64
import android.util.Log
import android.util.Xml
import androidx.core.text.HtmlCompat
import com.example.model.AtsProvider
import com.example.model.DiscoveredJob
import com.example.model.TargetCompany
import com.example.model.TargetCountry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

private const val TAG = "AtsBoardClient"
private const val MOBILE_BROWSER_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
private const val DESKTOP_BROWSER_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

class AtsBoardClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchJobsForCompany(company: TargetCompany): Result<List<DiscoveredJob>> =
        withContext(Dispatchers.IO) {
            try {
                val jobs = when (company.atsProvider) {
                    AtsProvider.GREENHOUSE -> fetchGreenhouse(company)
                    AtsProvider.LEVER -> fetchLever(company)
                    AtsProvider.ASHBY -> fetchAshby(company)
                    AtsProvider.LINKEDIN,
                    AtsProvider.INDEED,
                    AtsProvider.NAUKRI,
                    AtsProvider.REMOTIVE,
                    AtsProvider.ARBEITNOW -> emptyList()
                }
                Result.success(jobs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed fetching ${company.provider} board for ${company.boardSlug}", e)
                Result.failure(e)
            }
        }

    suspend fun fetchLinkedInJobs(
        roleQuery: String,
        country: TargetCountry,
        includeRemote: Boolean
    ): Result<List<DiscoveredJob>> = withContext(Dispatchers.IO) {
        val cleanQuery = roleQuery.trim()
        if (cleanQuery.isBlank()) return@withContext Result.success(emptyList())
        try {
            val encodedQ = urlEncode(cleanQuery)
            val locParam = if (country != TargetCountry.WORLDWIDE) {
                "&location=${urlEncode(country.searchLocation)}"
            } else {
                ""
            }
            val remoteParam = if (country == TargetCountry.WORLDWIDE && includeRemote) "" else ""
            val guestUrl =
                "https://www.linkedin.com/jobs-guest/jobs/api/seeMoreJobPostings/search?keywords=$encodedQ$locParam$remoteParam&start=0"

            val directResp = executeRawGet(
                url = guestUrl,
                accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                userAgent = DESKTOP_BROWSER_UA
            )

            if (directResp.code in 200..299 && directResp.body.isNotBlank()) {
                val parsed = parseLinkedInGuestHtml(directResp.body, cleanQuery)
                if (parsed.isNotEmpty() || !directResp.body.contains("authwall", ignoreCase = true)) {
                    return@withContext Result.success(parsed)
                }
            }

            // Fallback via Jina Reader on public LinkedIn search URL
            val publicSearchUrl =
                "https://www.linkedin.com/jobs/search?keywords=$encodedQ$locParam"
            val jinaResp = executeRawGet(
                url = "https://r.jina.ai/$publicSearchUrl",
                accept = "text/plain",
                userAgent = "ApplyPilot/1.0"
            )
            if (jinaResp.code in 200..299 && jinaResp.body.isNotBlank()) {
                val mdParsed = parseLinkedInMarkdown(jinaResp.body, country, cleanQuery)
                return@withContext Result.success(mdParsed)
            }

            Result.failure(
                IllegalStateException("LinkedIn rate-limited (HTTP ${directResp.code}). Try again in a moment.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "LinkedIn search failed for '$cleanQuery'", e)
            Result.failure(e)
        }
    }

    suspend fun fetchIndeedJobs(
        roleQuery: String,
        country: TargetCountry,
        includeRemote: Boolean
    ): Result<List<DiscoveredJob>> = withContext(Dispatchers.IO) {
        val cleanQuery = roleQuery.trim()
        if (cleanQuery.isBlank()) return@withContext Result.success(emptyList())
        var lastNetworkError: Exception? = null
        try {
            val encodedQ = urlEncode(cleanQuery)
            val locText = when {
                country != TargetCountry.WORLDWIDE -> country.searchLocation
                includeRemote -> "Remote"
                else -> ""
            }
            val encodedL = urlEncode(locText)
            val host = country.indeedHost
            val locPart = if (locText.isNotBlank()) " $locText" else ""

            // Tier 1: Bing HTML search on indexed Indeed job postings (Bing RSS is deprecated)
            val indeedUrlFilter: (String) -> Boolean = { u ->
                u.contains("indeed.", ignoreCase = true) &&
                    (u.contains("/viewjob", ignoreCase = true) ||
                        u.contains("/rc/clk", ignoreCase = true) ||
                        u.contains("/job", ignoreCase = true) ||
                        u.contains("/q-", ignoreCase = true) ||
                        u.contains("/cmp/", ignoreCase = true) ||
                        u.contains("jk=", ignoreCase = true))
            }
            runCatching {
                fetchSearchIndexViaBingHtml(
                    query = "site:$host $cleanQuery$locPart",
                    provider = AtsProvider.INDEED,
                    boardSlug = "indeed",
                    roleQuery = cleanQuery,
                    country = country,
                    urlFilter = indeedUrlFilter
                ).ifEmpty {
                    fetchSearchIndexViaBingHtml(
                        query = "$host $cleanQuery$locPart viewjob",
                        provider = AtsProvider.INDEED,
                        boardSlug = "indeed",
                        roleQuery = cleanQuery,
                        country = country,
                        urlFilter = indeedUrlFilter
                    )
                }
            }.onSuccess { jobs ->
                if (jobs.isNotEmpty()) return@withContext Result.success(jobs)
            }.onFailure { if (it is Exception) lastNetworkError = it }

            // Tier 2: Bing search rendered via Jina Reader (bypasses Bing bot wall)
            val bingSearchUrl = "https://www.bing.com/search?q=${urlEncode("site:$host $cleanQuery$locPart")}"
            runCatching {
                executeRawGet(
                    url = "https://r.jina.ai/$bingSearchUrl",
                    accept = "text/plain",
                    userAgent = "ApplyPilot/1.0"
                )
            }.onSuccess { jinaBing ->
                if (jinaBing.code in 200..299 && jinaBing.body.isNotBlank()) {
                    val parsed = parseGenericSearchMarkdown(
                        markdown = jinaBing.body,
                        provider = AtsProvider.INDEED,
                        boardSlug = "indeed",
                        roleQuery = cleanQuery,
                        country = country,
                        urlFilter = indeedUrlFilter
                    )
                    if (parsed.isNotEmpty()) return@withContext Result.success(parsed)
                }
            }.onFailure { if (it is Exception) lastNetworkError = it }

            // Tier 3: DuckDuckGo HTML search fallback for Indeed postings
            runCatching {
                fetchSearchIndexViaDuckDuckGo(
                    query = "site:$host $cleanQuery$locPart",
                    provider = AtsProvider.INDEED,
                    boardSlug = "indeed",
                    roleQuery = cleanQuery,
                    country = country,
                    urlFilter = indeedUrlFilter
                )
            }.onSuccess { jobs ->
                if (jobs.isNotEmpty()) return@withContext Result.success(jobs)
            }.onFailure { if (it is Exception) lastNetworkError = it }

            // Tier 4: Public Indeed search via Jina Reader (works when Cloudflare allows)
            val searchUrl = "https://$host/jobs?q=$encodedQ&l=$encodedL&sort=date"
            runCatching {
                executeRawGet(
                    url = "https://r.jina.ai/$searchUrl",
                    accept = "text/plain",
                    userAgent = "ApplyPilot/1.0"
                )
            }.onSuccess { jinaResp ->
                if (jinaResp.code in 200..299 &&
                    jinaResp.body.isNotBlank() &&
                    !jinaResp.body.contains("Just a moment", ignoreCase = true) &&
                    !jinaResp.body.contains("Enable JavaScript and cookies to continue", ignoreCase = true)
                ) {
                    val mdItems = parseIndeedMarkdown(jinaResp.body, country, cleanQuery)
                    if (mdItems.isNotEmpty()) {
                        return@withContext Result.success(mdItems)
                    }
                }
            }.onFailure { if (it is Exception) lastNetworkError = it }

            // Do not surface alarming 404/403 anti-bot card when other sources work
            if (lastNetworkError != null && lastNetworkError is java.io.IOException) {
                Result.failure(lastNetworkError!!)
            } else {
                Result.success(emptyList())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Indeed search failed for '$cleanQuery'", e)
            Result.failure(e)
        }
    }

    suspend fun fetchNaukriJobs(
        roleQuery: String,
        country: TargetCountry,
        includeRemote: Boolean
    ): Result<List<DiscoveredJob>> = withContext(Dispatchers.IO) {
        val cleanQuery = roleQuery.trim()
        if (cleanQuery.isBlank()) return@withContext Result.success(emptyList())
        var lastNetworkError: Exception? = null
        try {
            val encodedQ = urlEncode(cleanQuery)
            val roleSlug = cleanQuery.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "software-engineer" }
            val locQuery = if (country != TargetCountry.WORLDWIDE) {
                "&location=${urlEncode(country.searchLocation)}"
            } else {
                ""
            }
            val wfhQuery = if (country == TargetCountry.WORLDWIDE && includeRemote) "&wfhType=2" else ""
            val seoKey = when {
                country != TargetCountry.WORLDWIDE -> {
                    val locSlug = country.searchLocation.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                    "$roleSlug-jobs-in-$locSlug"
                }
                includeRemote -> "work-from-home-$roleSlug-jobs"
                else -> "$roleSlug-jobs"
            }

            // Tier 1: Direct Naukri Search API (succeeds on residential mobile IPs when headers match)
            val apiUrl =
                "https://www.naukri.com/jobapi/v3/search?noOfResults=20&urlType=search_by_keyword&searchType=adv&keyword=$encodedQ$locQuery$wfhQuery&pageNo=1&seoKey=$seoKey&src=jobsearchDesk"
            runCatching {
                executeNaukriGet(apiUrl, "https://www.naukri.com/$seoKey")
            }.onSuccess { apiResp ->
                if (apiResp.code in 200..299 && apiResp.body.trimStart().startsWith("{")) {
                    val parsed = parseNaukriJson(apiResp.body, cleanQuery, country)
                    if (parsed.isNotEmpty()) {
                        return@withContext Result.success(parsed)
                    }
                }
            }.onFailure { if (it is Exception) lastNetworkError = it }

            val locPart = if (country != TargetCountry.WORLDWIDE) " ${country.searchLocation}" else ""
            val searchQueries = buildList {
                add("site:naukri.com/job-listings $cleanQuery$locPart")
                if (country == TargetCountry.WORLDWIDE && includeRemote) {
                    add("site:naukri.com/job-listings $cleanQuery work from home")
                }
                add("naukri.com/job-listings $cleanQuery$locPart")
            }.distinct()

            // Tier 2: Bing HTML search for indexed Naukri job-listings (avoid over-filtering Worldwide with "remote")
            val naukriUrlFilter: (String) -> Boolean = { u ->
                u.contains("naukri.com/job-listings", ignoreCase = true) ||
                    u.contains("naukri.com/jd/", ignoreCase = true)
            }
            for (bingQuery in searchQueries) {
                runCatching {
                    fetchSearchIndexViaBingHtml(
                        query = bingQuery,
                        provider = AtsProvider.NAUKRI,
                        boardSlug = "naukri",
                        roleQuery = cleanQuery,
                        country = country,
                        urlFilter = naukriUrlFilter
                    )
                }.onSuccess { jobs ->
                    if (jobs.isNotEmpty()) return@withContext Result.success(jobs)
                }.onFailure { if (it is Exception) lastNetworkError = it }
            }

            // Tier 3: Bing search rendered via Jina Reader for Naukri job-listings
            val bingSearchUrl = "https://www.bing.com/search?q=${urlEncode(searchQueries.first())}"
            runCatching {
                executeRawGet(
                    url = "https://r.jina.ai/$bingSearchUrl",
                    accept = "text/plain",
                    userAgent = "ApplyPilot/1.0"
                )
            }.onSuccess { jinaBing ->
                if (jinaBing.code in 200..299 && jinaBing.body.isNotBlank()) {
                    val parsed = parseGenericSearchMarkdown(
                        markdown = jinaBing.body,
                        provider = AtsProvider.NAUKRI,
                        boardSlug = "naukri",
                        roleQuery = cleanQuery,
                        country = country,
                        urlFilter = naukriUrlFilter
                    )
                    if (parsed.isNotEmpty()) return@withContext Result.success(parsed)
                }
            }.onFailure { if (it is Exception) lastNetworkError = it }

            // Tier 4: DuckDuckGo HTML search fallback for Naukri job-listings
            runCatching {
                fetchSearchIndexViaDuckDuckGo(
                    query = searchQueries.first(),
                    provider = AtsProvider.NAUKRI,
                    boardSlug = "naukri",
                    roleQuery = cleanQuery,
                    country = country,
                    urlFilter = naukriUrlFilter
                )
            }.onSuccess { jobs ->
                if (jobs.isNotEmpty()) return@withContext Result.success(jobs)
            }.onFailure { if (it is Exception) lastNetworkError = it }

            // Tier 5: Public Naukri listing URL via Jina Reader
            val publicUrls = listOfNotNull(
                "https://www.naukri.com/$seoKey",
                if (country == TargetCountry.WORLDWIDE) "https://www.naukri.com/$roleSlug-jobs" else null
            )
            for (publicUrl in publicUrls) {
                runCatching {
                    executeRawGet(
                        url = "https://r.jina.ai/$publicUrl",
                        accept = "text/plain",
                        userAgent = "ApplyPilot/1.0"
                    )
                }.onSuccess { jinaResp ->
                    if (jinaResp.code in 200..299 &&
                        jinaResp.body.isNotBlank() &&
                        !jinaResp.body.contains("Access Denied", ignoreCase = true)
                    ) {
                        val mdJobs = parseNaukriMarkdown(jinaResp.body, country, cleanQuery)
                        if (mdJobs.isNotEmpty()) {
                            return@withContext Result.success(mdJobs)
                        }
                    }
                }.onFailure { if (it is Exception) lastNetworkError = it }
            }

            if (lastNetworkError != null && lastNetworkError is java.io.IOException) {
                Result.failure(lastNetworkError!!)
            } else {
                Result.success(emptyList())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Naukri search failed for '$cleanQuery'", e)
            Result.failure(e)
        }
    }

    suspend fun fetchRemotiveJobs(roleQuery: String): Result<List<DiscoveredJob>> =
        withContext(Dispatchers.IO) {
            val cleanQuery = roleQuery.trim()
            try {
                val url = if (cleanQuery.isBlank()) {
                    "https://remotive.com/api/remote-jobs?limit=25"
                } else {
                    "https://remotive.com/api/remote-jobs?search=${urlEncode(cleanQuery)}&limit=25"
                }
                val body = executeGet(url)
                val root = JSONObject(body)
                val jobsArr = root.optJSONArray("jobs") ?: JSONArray()
                val result = mutableListOf<DiscoveredJob>()
                for (i in 0 until jobsArr.length()) {
                    val obj = jobsArr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", i.toLong()).toString()
                    val title = stripHtml(obj.optString("title"))
                    if (title.isBlank()) continue
                    val company = stripHtml(obj.optString("company_name")).ifBlank { "Company on Remotive" }
                    val rawLoc = stripHtml(obj.optString("candidate_required_location"))
                    val location = when {
                        rawLoc.isBlank() -> "Remote (Worldwide)"
                        rawLoc.contains("remote", ignoreCase = true) || rawLoc.contains("worldwide", ignoreCase = true) -> rawLoc
                        else -> "Remote • $rawLoc"
                    }
                    val dept = stripHtml(obj.optString("category"))
                    val jobUrl = obj.optString("url").trim()
                    val salary = obj.optString("salary").trim()
                    val plainDesc = stripHtml(obj.optString("description")).let { desc ->
                        if (salary.isNotBlank()) "Salary: $salary\n\n$desc" else desc
                    }.ifBlank { "$title at $company ($location)" }

                    result.add(
                        DiscoveredJob(
                            externalId = "rm_$id",
                            companyName = company,
                            boardSlug = "remotive",
                            provider = AtsProvider.REMOTIVE,
                            title = title,
                            location = location,
                            department = dept.ifBlank { cleanQuery },
                            url = jobUrl,
                            descriptionText = plainDesc.take(15000),
                            needsFullDescription = plainDesc.length < 200
                        )
                    )
                }
                Result.success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Remotive search failed for '$cleanQuery'", e)
                Result.failure(e)
            }
        }

    suspend fun fetchArbeitnowJobs(): Result<List<DiscoveredJob>> =
        withContext(Dispatchers.IO) {
            try {
                val body = executeGet("https://www.arbeitnow.com/api/job-board-api")
                val root = JSONObject(body)
                val dataArr = root.optJSONArray("data") ?: JSONArray()
                val result = mutableListOf<DiscoveredJob>()
                for (i in 0 until dataArr.length()) {
                    val obj = dataArr.optJSONObject(i) ?: continue
                    val slug = obj.optString("slug").trim().ifBlank { i.toString() }
                    val title = stripHtml(obj.optString("title"))
                    if (title.isBlank()) continue
                    val company = stripHtml(obj.optString("company_name")).ifBlank { "Company on Arbeitnow" }
                    val isRemote = obj.optBoolean("remote", false)
                    val rawLoc = stripHtml(obj.optString("location"))
                    val location = when {
                        isRemote && rawLoc.isBlank() -> "Remote"
                        isRemote && !rawLoc.contains("remote", ignoreCase = true) -> "Remote • $rawLoc"
                        rawLoc.isNotBlank() -> rawLoc
                        else -> "Flexible"
                    }
                    val tags = obj.optJSONArray("tags")?.let { arr ->
                        (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }
                            .joinToString(", ")
                    }.orEmpty()
                    val jobUrl = obj.optString("url").trim()
                    val plainDesc = stripHtml(obj.optString("description")).ifBlank {
                        "$title at $company ($location)"
                    }
                    result.add(
                        DiscoveredJob(
                            externalId = "an_$slug",
                            companyName = company,
                            boardSlug = "arbeitnow",
                            provider = AtsProvider.ARBEITNOW,
                            title = title,
                            location = location,
                            department = tags,
                            url = jobUrl,
                            descriptionText = plainDesc.take(15000),
                            needsFullDescription = plainDesc.length < 200
                        )
                    )
                }
                Result.success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Arbeitnow board fetch failed", e)
                Result.failure(e)
            }
        }

    suspend fun hydrateJobDescription(job: DiscoveredJob): Result<String> =
        withContext(Dispatchers.IO) {
            if (!job.needsFullDescription && job.descriptionText.length >= 250) {
                return@withContext Result.success(job.descriptionText)
            }
            try {
                if (job.provider == AtsProvider.LINKEDIN) {
                    val jobId = job.externalId.removePrefix("li_")
                        .takeIf { it.all(Char::isDigit) && it.isNotBlank() }
                        ?: Regex("/jobs/view/(?:[^/?]*-)?(\\d+)").find(job.url)?.groupValues?.get(1)
                    if (!jobId.isNullOrBlank()) {
                        val hydrated = fetchLinkedInJobDetailById(jobId)
                        if (!hydrated.isNullOrBlank()) {
                            return@withContext Result.success(hydrated.take(15000))
                        }
                    }
                } else if (job.provider == AtsProvider.NAUKRI) {
                    val jobId = job.externalId.removePrefix("nk_")
                        .takeIf { it.all(Char::isDigit) && it.isNotBlank() }
                        ?: extractNaukriJobId(job.url)
                    if (!jobId.isNullOrBlank()) {
                        val hydrated = fetchNaukriJobDetailById(jobId)
                        if (!hydrated.isNullOrBlank()) {
                            return@withContext Result.success(hydrated.take(15000))
                        }
                    }
                }
                if (job.url.isNotBlank()) {
                    val urlRes = fetchJobDescriptionFromUrl(job.url)
                    if (urlRes.isSuccess) return@withContext urlRes
                }
                Result.success(job.descriptionText)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed hydrating full JD for ${job.url}", e)
                Result.success(job.descriptionText)
            }
        }

    suspend fun fetchJobDescriptionFromUrl(rawUrl: String): Result<String> =
        withContext(Dispatchers.IO) {
            val extractedUrl = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
                .find(rawUrl.trim())
                ?.value
                ?.trimEnd(',', '.', ';', ')', ']')
                ?: rawUrl.trim()
            val trimmed = extractedUrl
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid https:// job URL"))
            }
            try {
                // Fast structured extraction for Naukri URLs (including Android app share URLs)
                if (trimmed.contains("naukri.com", ignoreCase = true)) {
                    val naukriId = extractNaukriJobId(trimmed)
                    if (!naukriId.isNullOrBlank()) {
                        val naukriText = fetchNaukriJobDetailById(naukriId)
                        if (!naukriText.isNullOrBlank() && naukriText.length >= 100) {
                            return@withContext Result.success(naukriText.take(15000))
                        }
                    }
                }

                // Fast structured extraction for LinkedIn job URLs
                if (trimmed.contains("linkedin.com/jobs", ignoreCase = true)) {
                    val liId = Regex("/jobs/view/(?:[^/?]*-)?(\\d+)").find(trimmed)?.groupValues?.get(1)
                    if (!liId.isNullOrBlank()) {
                        val liText = fetchLinkedInJobDetailById(liId)
                        if (!liText.isNullOrBlank() && liText.length >= 100) {
                            return@withContext Result.success(liText.take(15000))
                        }
                    }
                }

                // Attempt clean Markdown extraction via Jina Reader
                val jinaRequest = Request.Builder()
                    .url("https://r.jina.ai/$trimmed")
                    .header("Accept", "text/plain")
                    .build()

                httpClient.newCall(jinaRequest).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = scrubCssNoise(resp.body?.string().orEmpty())
                        if (!isJunkOrBlockedPage(body)) {
                            return@withContext Result.success(body.take(15000))
                        }
                    }
                }

                // Fallback: direct Desktop fetch -> JSON-LD JobPosting -> redirect ID -> clean HTML strip
                val directRequest = Request.Builder()
                    .url(trimmed)
                    .header("User-Agent", DESKTOP_BROWSER_UA)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()

                httpClient.newCall(directRequest).execute().use { resp ->
                    val finalUrl = resp.request.url.toString()
                    if (finalUrl.contains("naukri.com", ignoreCase = true)) {
                        val redirectedId = extractNaukriJobId(finalUrl)
                        if (!redirectedId.isNullOrBlank()) {
                            val naukriText = fetchNaukriJobDetailById(redirectedId)
                            if (!naukriText.isNullOrBlank() && !isJunkOrBlockedPage(naukriText)) {
                                return@withContext Result.success(naukriText.take(15000))
                            }
                        }
                    }

                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Could not load URL (HTTP ${resp.code}). Open the posting and paste the job description text below.")
                        )
                    }
                    val html = resp.body?.string().orEmpty()
                    val jsonLd = extractJobPostingFromJsonLd(html)
                    if (!jsonLd.isNullOrBlank() && !isJunkOrBlockedPage(jsonLd)) {
                        return@withContext Result.success(jsonLd.take(15000))
                    }

                    val plain = scrubCssNoise(stripHtml(html))
                    if (isJunkOrBlockedPage(plain)) {
                        return@withContext Result.failure(
                            IllegalStateException("This job site blocks automated reading behind an app shell or bot check. Please copy the job description text and paste it below directly.")
                        )
                    }
                    Result.success(plain.take(15000))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching JD URL: $trimmed", e)
                Result.failure(e)
            }
        }

    private fun extractNaukriJobId(url: String): String? {
        val beforeQuery = url.substringBefore("?").substringBefore("#")
        return Regex("(?:job-listings-[^/]*-|/)(\\d{8,14})/?$").find(beforeQuery)?.groupValues?.get(1)
            ?: Regex("[?&]jobId=(\\d{8,14})").find(url)?.groupValues?.get(1)
    }

    private fun fetchNaukriJobDetailById(jobId: String): String? {
        return try {
            val detailResp = executeNaukriGet("https://www.naukri.com/jobapi/v4/job/$jobId")
            if (detailResp.code in 200..299 && detailResp.body.trimStart().startsWith("{")) {
                val root = JSONObject(detailResp.body)
                val details = root.optJSONObject("jobDetails") ?: root
                val title = stripHtml(details.optString("title"))
                val company = stripHtml(
                    details.optJSONObject("companyDetail")?.optString("name").orEmpty()
                        .ifBlank { details.optString("companyName") }
                )
                val htmlDesc = details.optString("description")
                    .ifBlank { details.optString("jobDescription") }
                val skills = details.optJSONArray("keySkills")?.let { arr ->
                    (0 until arr.length()).mapNotNull { idx ->
                        arr.optJSONObject(idx)?.optString("label")?.takeIf { it.isNotBlank() }
                    }.joinToString(", ")
                }.orEmpty()
                val plainDesc = stripHtml(htmlDesc)
                buildString {
                    if (title.isNotBlank()) appendLine(title)
                    if (company.isNotBlank()) appendLine("Company: $company")
                    if (plainDesc.isNotBlank()) {
                        appendLine()
                        appendLine(plainDesc)
                    }
                    if (skills.isNotBlank()) {
                        appendLine()
                        appendLine("Key Skills: $skills")
                    }
                }.trim().takeIf { it.length >= 80 }
            } else null
        } catch (e: Exception) {
            Log.w(TAG, "Naukri detail API fetch failed for jobId=$jobId", e)
            null
        }
    }

    private fun fetchLinkedInJobDetailById(jobId: String): String? {
        return try {
            val detailResp = executeRawGet(
                url = "https://www.linkedin.com/jobs-guest/jobs/api/jobPosting/$jobId",
                accept = "text/html,application/xhtml+xml",
                userAgent = MOBILE_BROWSER_UA
            )
            if (detailResp.code in 200..299 && detailResp.body.isNotBlank()) {
                val markupMatch = Regex(
                    "<div[^>]*class=\"[^\"]*(?:show-more-less-html__markup|description__text)[^\"]*\"[^>]*>([\\s\\S]*?)</div>",
                    RegexOption.IGNORE_CASE
                ).find(detailResp.body)
                val extracted = stripHtml(markupMatch?.groupValues?.get(1) ?: detailResp.body)
                extracted.takeIf { it.length >= 100 }
            } else null
        } catch (e: Exception) {
            Log.w(TAG, "LinkedIn detail API fetch failed for jobId=$jobId", e)
            null
        }
    }

    private fun extractJobPostingFromJsonLd(html: String): String? {
        val ldRegex = Regex(
            "<script[^>]*type=[\"']application/ld\\+json[\"'][^>]*>([\\s\\S]*?)</script>",
            RegexOption.IGNORE_CASE
        )
        for (match in ldRegex.findAll(html)) {
            val rawJson = match.groupValues[1].trim()
            if (!rawJson.contains("JobPosting", ignoreCase = true)) continue
            try {
                val obj = findJobPostingObject(rawJson) ?: continue
                val title = stripHtml(obj.optString("title"))
                val company = stripHtml(obj.optJSONObject("hiringOrganization")?.optString("name").orEmpty())
                val desc = stripHtml(obj.optString("description"))
                val skills = stripHtml(obj.optString("skills"))
                if (desc.length >= 80) {
                    return buildString {
                        if (title.isNotBlank()) appendLine(title)
                        if (company.isNotBlank()) appendLine("Company: $company")
                        appendLine()
                        appendLine(desc)
                        if (skills.isNotBlank()) {
                            appendLine()
                            appendLine("Skills: $skills")
                        }
                    }.trim()
                }
            } catch (_: Exception) {
                // Skip malformed JSON-LD block
            }
        }
        return null
    }

    private fun findJobPostingObject(rawJson: String): JSONObject? {
        val trimmed = rawJson.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.optString("@type").equals("JobPosting", ignoreCase = true)) return item
            }
            return null
        }
        if (trimmed.startsWith("{")) {
            val obj = JSONObject(trimmed)
            if (obj.optString("@type").equals("JobPosting", ignoreCase = true)) return obj
            val graph = obj.optJSONArray("@graph")
            if (graph != null) {
                for (i in 0 until graph.length()) {
                    val item = graph.optJSONObject(i) ?: continue
                    if (item.optString("@type").equals("JobPosting", ignoreCase = true)) return item
                }
            }
        }
        return null
    }

    private fun parseLinkedInGuestHtml(html: String, roleQuery: String): List<DiscoveredJob> {
        val liRegex = Regex("<li[^>]*>([\\s\\S]*?)</li>", RegexOption.IGNORE_CASE)
        val urnRegex = Regex("urn:li:jobPosting:(\\d+)")
        val linkRegex = Regex("href=\"(https://[^\"]*linkedin\\.com/jobs/view/[^\"]+)\"")
        val urlIdRegex = Regex("/jobs/view/(?:[^/?\"#]*-)?(\\d+)")
        val titleRegex = Regex("<(?:h3|h4|a|span)[^>]*class=\"[^\"]*base-search-card__title[^\"]*\"[^>]*>([\\s\\S]*?)</(?:h3|h4|a|span)>", RegexOption.IGNORE_CASE)
        val titleFallbackRegex = Regex("<h3[^>]*class=\"[^\"]*title[^\"]*\"[^>]*>([\\s\\S]*?)</h3>", RegexOption.IGNORE_CASE)
        val companyRegex = Regex("<(?:h4|h5|p|div|span|a)[^>]*class=\"[^\"]*(?:base-search-card__subtitle|job-search-card__company-name|subtitle|hidden-nested-link)[^\"]*\"[^>]*>([\\s\\S]*?)</(?:h4|h5|p|div|span|a)>", RegexOption.IGNORE_CASE)
        val locRegex = Regex("<span[^>]*class=\"[^\"]*location[^\"]*\"[^>]*>([\\s\\S]*?)</span>", RegexOption.IGNORE_CASE)
        val timeRegex = Regex("<time[^>]*>([\\s\\S]*?)</time>", RegexOption.IGNORE_CASE)

        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()

        for (match in liRegex.findAll(html)) {
            val card = match.groupValues[1]
            val rawLink = linkRegex.find(card)?.groupValues?.get(1).orEmpty()
                .replace("&amp;", "&")
            val jobId = urnRegex.find(card)?.groupValues?.get(1)
                ?: urlIdRegex.find(rawLink)?.groupValues?.get(1)
                ?: continue
            if (!seenIds.add(jobId)) continue

            val title = stripHtml(
                (titleRegex.find(card) ?: titleFallbackRegex.find(card))?.groupValues?.get(1).orEmpty()
            )
            val htmlCompany = companyRegex.findAll(card)
                .map { stripHtml(it.groupValues[1]) }
                .firstOrNull { it.isNotBlank() && !it.equals(title, ignoreCase = true) }
                .orEmpty()
            val company = htmlCompany
                .ifBlank { extractCompanyFromLinkedInSlug(rawLink) }
                .ifBlank { "Company on LinkedIn" }
            val location = stripHtml(locRegex.find(card)?.groupValues?.get(1).orEmpty())
                .ifBlank { "Flexible" }
            val posted = stripHtml(timeRegex.find(card)?.groupValues?.get(1).orEmpty())
            if (title.isBlank()) continue

            val cleanUrl = "https://www.linkedin.com/jobs/view/$jobId"
            val summaryDesc = buildString {
                append("$title at $company")
                append("\nLocation: $location")
                if (posted.isNotBlank()) append("\nPosted: $posted")
                append("\nSource: LinkedIn ($roleQuery)")
            }

            jobs.add(
                DiscoveredJob(
                    externalId = "li_$jobId",
                    companyName = company,
                    boardSlug = "linkedin",
                    provider = AtsProvider.LINKEDIN,
                    title = title,
                    location = location,
                    department = if (posted.isNotBlank()) posted else roleQuery,
                    url = cleanUrl,
                    descriptionText = summaryDesc,
                    needsFullDescription = true
                )
            )
        }
        return jobs
    }

    private fun extractCompanyFromLinkedInSlug(url: String): String {
        val path = url.substringBefore("?").substringAfter("/jobs/view/", "")
        if (path.isBlank()) return ""
        val slug = Regex("-at-([a-z0-9-]+)-\\d+$", RegexOption.IGNORE_CASE).find(path)?.groupValues?.get(1)
            ?: return ""
        return slug.split("-")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            .take(80)
    }

    private fun parseLinkedInMarkdown(
        markdown: String,
        country: TargetCountry,
        roleQuery: String
    ): List<DiscoveredJob> {
        val linkRegex = Regex("\\[([^\\]\\n]{3,140})]\\((https://[^)\\s]*linkedin\\.com/jobs/view/[^)\\s]+)\\)")
        val urlIdRegex = Regex("/jobs/view/(?:[^/?#]*-)?(\\d+)")
        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()

        for (match in linkRegex.findAll(markdown)) {
            val title = cleanMarkdownLine(match.groupValues[1])
            val rawUrl = match.groupValues[2].trim()
            val url = rawUrl.substringBefore("?")
            if (title.equals("Sign in", ignoreCase = true) || title.length < 4) continue
            val jobId = urlIdRegex.find(url)?.groupValues?.get(1) ?: url.hashCode().toUInt().toString()
            if (!seenIds.add(jobId)) continue

            val afterText = markdown.substring(match.range.last + 1, minOf(markdown.length, match.range.last + 300))
            val lines = afterText.lines()
                .map { cleanMarkdownLine(it) }
                .filter { line ->
                    line.length >= 2 &&
                        line.any(Char::isLetterOrDigit) &&
                        !line.equals(title, ignoreCase = true) &&
                        !line.equals("Sign in", ignoreCase = true) &&
                        !line.equals("Apply", ignoreCase = true)
                }
            val company = lines.firstOrNull()?.take(80)
                ?.ifBlank { null }
                ?: extractCompanyFromLinkedInSlug(rawUrl).ifBlank { "Company on LinkedIn" }
            val location = lines.drop(1).firstOrNull { !it.contains("ago", ignoreCase = true) }?.take(80)
                ?: country.searchLocation.ifBlank { "Flexible" }

            jobs.add(
                DiscoveredJob(
                    externalId = "li_$jobId",
                    companyName = company,
                    boardSlug = "linkedin",
                    provider = AtsProvider.LINKEDIN,
                    title = title,
                    location = location,
                    department = roleQuery,
                    url = url,
                    descriptionText = "$title at $company\nLocation: $location\nSource: LinkedIn",
                    needsFullDescription = true
                )
            )
        }
        return jobs
    }

    private fun cleanMarkdownLine(line: String): String {
        return line
            .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), " ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            .replace(Regex("^[#>*\\-\\s]+"), "")
            .replace("**", "")
            .replace("__", "")
            .trim()
    }

    private fun parseIndeedRss(
        xml: String,
        roleQuery: String,
        country: TargetCountry
    ): List<DiscoveredJob> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()
        var inItem = false
        var tagName = ""
        var rawTitle = ""
        var link = ""
        var desc = ""
        var sourceName = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    tagName = parser.name.orEmpty().lowercase()
                    if (tagName == "item") {
                        inItem = true
                        rawTitle = ""
                        link = ""
                        desc = ""
                        sourceName = ""
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inItem) {
                        val txt = parser.text.orEmpty()
                        when (tagName) {
                            "title" -> rawTitle += txt
                            "link" -> link += txt
                            "description" -> desc += txt
                            "source" -> sourceName += txt
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val closed = parser.name.orEmpty().lowercase()
                    if (closed == "item" && inItem) {
                        inItem = false
                        val cleanTitleLine = stripHtml(rawTitle)
                        val cleanLink = link.trim()
                        if (cleanTitleLine.isNotBlank() && cleanLink.isNotBlank()) {
                            val parts = cleanTitleLine.split(" - ").map { it.trim() }.filter { it.isNotEmpty() }
                            val title = parts.firstOrNull().orEmpty().ifBlank { cleanTitleLine }
                            val company = sourceName.trim().ifBlank {
                                if (parts.size >= 2) parts[1] else "Employer on Indeed"
                            }
                            val location = if (parts.size >= 3) {
                                parts.drop(2).joinToString(" - ")
                            } else {
                                country.searchLocation.ifBlank { "Flexible" }
                            }
                            val jk = Regex("[?&]jk=([a-zA-Z0-9_-]+)").find(cleanLink)?.groupValues?.get(1)
                                ?: cleanLink.hashCode().toUInt().toString()
                            if (seenIds.add(jk)) {
                                val plainDesc = stripHtml(desc)
                                jobs.add(
                                    DiscoveredJob(
                                        externalId = "in_$jk",
                                        companyName = company,
                                        boardSlug = "indeed",
                                        provider = AtsProvider.INDEED,
                                        title = title,
                                        location = location,
                                        department = roleQuery,
                                        url = cleanLink,
                                        descriptionText = plainDesc.ifBlank { "$title at $company ($location)" },
                                        needsFullDescription = plainDesc.length < 350
                                    )
                                )
                            }
                        }
                    }
                    tagName = ""
                }
            }
            eventType = parser.next()
        }
        return jobs
    }

    private fun parseIndeedMarkdown(
        markdown: String,
        country: TargetCountry,
        roleQuery: String
    ): List<DiscoveredJob> {
        val linkRegex = Regex(
            "\\[([^\\]\\n]{4,140})]\\((https?://[^)\\s]*indeed\\.[^)\\s]*(?:viewjob|rc/clk|pagead/clk)[^)\\s]*)\\)"
        )
        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()

        for (match in linkRegex.findAll(markdown)) {
            val title = match.groupValues[1].trim()
            val url = match.groupValues[2].trim()
            val jk = Regex("[?&](?:jk|fccid)=([a-zA-Z0-9_-]+)").find(url)?.groupValues?.get(1)
                ?: url.hashCode().toUInt().toString()
            if (!seenIds.add(jk)) continue

            val after = markdown.substring(match.range.last + 1, minOf(markdown.length, match.range.last + 220))
            val lines = after.lines().map { it.trim() }.filter {
                it.isNotBlank() &&
                    !it.startsWith("[") &&
                    !it.startsWith("!") &&
                    !it.startsWith("#") &&
                    !it.startsWith("-") &&
                    !it.startsWith("*") &&
                    it.any(Char::isLetterOrDigit)
            }
            val company = lines.firstOrNull()?.take(80) ?: "Employer on Indeed"
            val location = lines.getOrNull(1)?.take(80)
                ?: country.searchLocation.ifBlank { "Flexible" }

            jobs.add(
                DiscoveredJob(
                    externalId = "in_$jk",
                    companyName = company,
                    boardSlug = "indeed",
                    provider = AtsProvider.INDEED,
                    title = title,
                    location = location,
                    department = roleQuery,
                    url = url,
                    descriptionText = "$title at $company\nLocation: $location\nSource: Indeed",
                    needsFullDescription = true
                )
            )
        }
        return jobs
    }

    private fun parseNaukriJson(
        body: String,
        roleQuery: String,
        country: TargetCountry
    ): List<DiscoveredJob> {
        val root = JSONObject(body)
        val details = root.optJSONArray("jobDetails") ?: return emptyList()
        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()

        for (i in 0 until details.length()) {
            val obj = details.optJSONObject(i) ?: continue
            val jobId = obj.optString("jobId").trim().ifBlank { i.toString() }
            if (!seenIds.add(jobId)) continue

            val title = stripHtml(obj.optString("title"))
            if (title.isBlank()) continue
            val company = stripHtml(obj.optString("companyName")).ifBlank { "Employer on Naukri" }

            var location = ""
            var experience = ""
            val placeholders = obj.optJSONArray("placeholders")
            if (placeholders != null) {
                for (pIdx in 0 until placeholders.length()) {
                    val pObj = placeholders.optJSONObject(pIdx) ?: continue
                    val type = pObj.optString("type")
                    val label = pObj.optString("label").trim()
                    if (type.equals("location", ignoreCase = true) && label.isNotBlank()) {
                        location = label
                    } else if (type.equals("experience", ignoreCase = true) && label.isNotBlank()) {
                        experience = label
                    }
                }
            }
            if (location.isBlank()) {
                location = if (country == TargetCountry.INDIA || country == TargetCountry.WORLDWIDE) {
                    "India"
                } else {
                    country.searchLocation
                }
            }

            val rawUrl = obj.optString("jdURL").trim()
            val fullUrl = when {
                rawUrl.startsWith("http") -> rawUrl
                rawUrl.startsWith("/") -> "https://www.naukri.com$rawUrl"
                rawUrl.isNotBlank() -> "https://www.naukri.com/$rawUrl"
                else -> "https://www.naukri.com/job-listings-$jobId"
            }

            val snippet = stripHtml(obj.optString("jobDescription"))
            val skills = obj.optString("tagsAndSkills").trim()
            val desc = buildString {
                if (snippet.isNotBlank()) append(snippet) else append("$title at $company ($location)")
                if (experience.isNotBlank()) append("\nExperience: $experience")
                if (skills.isNotBlank()) append("\nSkills: $skills")
            }.trim()

            jobs.add(
                DiscoveredJob(
                    externalId = "nk_$jobId",
                    companyName = company,
                    boardSlug = "naukri",
                    provider = AtsProvider.NAUKRI,
                    title = title,
                    location = location,
                    department = roleQuery,
                    url = fullUrl,
                    descriptionText = desc,
                    needsFullDescription = snippet.length < 300
                )
            )
        }
        return jobs
    }

    private fun parseNaukriMarkdown(
        markdown: String,
        country: TargetCountry,
        roleQuery: String
    ): List<DiscoveredJob> {
        val linkRegex = Regex("\\[([^\\]\\n]{4,140})]\\((https?://[^)\\s]*naukri\\.com/job-listings-[^)\\s]+)\\)")
        val idRegex = Regex("-(\\d{8,14})(?:\\?|$)")
        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()

        for (match in linkRegex.findAll(markdown)) {
            val title = cleanMarkdownLine(match.groupValues[1])
            if (title.length < 4) continue
            val url = match.groupValues[2].trim().substringBefore("?")
            val jobId = idRegex.find(url)?.groupValues?.get(1) ?: url.hashCode().toUInt().toString()
            if (!seenIds.add(jobId)) continue

            val after = markdown.substring(match.range.last + 1, minOf(markdown.length, match.range.last + 260))
            val lines = after.lines()
                .map { cleanMarkdownLine(it) }
                .filter {
                    it.length >= 2 &&
                        !it.equals(title, ignoreCase = true) &&
                        it.any(Char::isLetterOrDigit)
                }
            val company = lines.firstOrNull()?.take(80) ?: "Employer on Naukri"
            val location = lines.drop(1).firstOrNull { line ->
                !line.contains("yrs", ignoreCase = true) &&
                    !line.contains("lacs", ignoreCase = true) &&
                    !line.contains("reviews", ignoreCase = true)
            }?.take(80) ?: if (country == TargetCountry.WORLDWIDE) "India" else country.searchLocation

            jobs.add(
                DiscoveredJob(
                    externalId = "nk_$jobId",
                    companyName = company,
                    boardSlug = "naukri",
                    provider = AtsProvider.NAUKRI,
                    title = title,
                    location = location,
                    department = roleQuery,
                    url = url,
                    descriptionText = "$title at $company\nLocation: $location\nSource: Naukri",
                    needsFullDescription = true
                )
            )
        }
        return jobs
    }

    private fun fetchSearchIndexViaBingHtml(
        query: String,
        provider: AtsProvider,
        boardSlug: String,
        roleQuery: String,
        country: TargetCountry,
        urlFilter: (String) -> Boolean
    ): List<DiscoveredJob> {
        val url = "https://www.bing.com/search?q=${urlEncode(query)}&count=20"
        val resp = executeRawGet(
            url = url,
            accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            userAgent = DESKTOP_BROWSER_UA
        )
        if (resp.code !in 200..299 || resp.body.isBlank()) {
            return emptyList()
        }

        val algoRegex = Regex("<li[^>]*class=\"[^\"]*b_algo[^\"]*\"[^>]*>([\\s\\S]*?)</li>", RegexOption.IGNORE_CASE)
        val h2LinkRegex = Regex("<h2[^>]*>[\\s\\S]*?<a[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>[\\s\\S]*?</h2>", RegexOption.IGNORE_CASE)
        val snippetRegex = Regex("<p[^>]*>([\\s\\S]*?)</p>", RegexOption.IGNORE_CASE)

        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()

        for (block in algoRegex.findAll(resp.body)) {
            val content = block.groupValues[1]
            val linkMatch = h2LinkRegex.find(content) ?: continue
            val rawHref = linkMatch.groupValues[1].replace("&amp;", "&")
            val cleanLink = unwrapBingTrackingUrl(rawHref)
            val cleanTitle = stripHtml(linkMatch.groupValues[2])
            if (cleanLink.isBlank() || cleanTitle.isBlank() || !urlFilter(cleanLink)) continue
            val snippet = stripHtml(snippetRegex.find(content)?.groupValues?.get(1).orEmpty())
            val job = buildIndexedJob(
                rawTitle = cleanTitle,
                url = cleanLink,
                snippet = snippet,
                provider = provider,
                boardSlug = boardSlug,
                roleQuery = roleQuery,
                country = country
            )
            if (job != null && seenIds.add(job.externalId)) {
                jobs.add(job)
            }
        }
        return jobs
    }

    private fun parseGenericSearchMarkdown(
        markdown: String,
        provider: AtsProvider,
        boardSlug: String,
        roleQuery: String,
        country: TargetCountry,
        urlFilter: (String) -> Boolean
    ): List<DiscoveredJob> {
        val linkRegex = Regex("\\[([^\\]\\n]{4,160})]\\((https?://[^)\\s]+)\\)")
        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()

        for (match in linkRegex.findAll(markdown)) {
            val rawTitle = cleanMarkdownLine(match.groupValues[1])
            val cleanUrl = unwrapBingTrackingUrl(match.groupValues[2].trim())
            if (rawTitle.length < 4 || !urlFilter(cleanUrl)) continue

            val after = markdown.substring(match.range.last + 1, minOf(markdown.length, match.range.last + 280))
            val snippet = after.lines()
                .map { cleanMarkdownLine(it) }
                .firstOrNull { it.length > 20 && !it.startsWith("http") }
                .orEmpty()

            val job = buildIndexedJob(
                rawTitle = rawTitle,
                url = cleanUrl,
                snippet = snippet,
                provider = provider,
                boardSlug = boardSlug,
                roleQuery = roleQuery,
                country = country
            )
            if (job != null && seenIds.add(job.externalId)) {
                jobs.add(job)
            }
        }
        return jobs
    }

    private fun unwrapBingTrackingUrl(rawLink: String): String {
        val trimmed = rawLink.trim()
        if (!trimmed.contains("bing.com/ck/a", ignoreCase = true)) return trimmed
        val encoded = Regex("[?&]u=a1([A-Za-z0-9_-]+)").find(trimmed)?.groupValues?.get(1)
            ?: return trimmed
        return runCatching {
            val bytes = Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            val decoded = String(bytes, StandardCharsets.UTF_8).trim()
            if (decoded.startsWith("http://") || decoded.startsWith("https://")) decoded else trimmed
        }.getOrDefault(trimmed)
    }

    private fun fetchSearchIndexViaDuckDuckGo(
        query: String,
        provider: AtsProvider,
        boardSlug: String,
        roleQuery: String,
        country: TargetCountry,
        urlFilter: (String) -> Boolean
    ): List<DiscoveredJob> {
        val url = "https://html.duckduckgo.com/html/?q=${urlEncode(query)}"
        val resp = executeRawGet(
            url = url,
            accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            userAgent = MOBILE_BROWSER_UA
        )
        if (resp.code !in 200..299 || resp.body.isBlank()) return emptyList()

        val resultAnchorRegex = Regex(
            "<a[^>]*class=\"[^\"]*result__a[^\"]*\"[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>",
            RegexOption.IGNORE_CASE
        )
        val snippetRegex = Regex(
            "<a[^>]*class=\"[^\"]*result__snippet[^\"]*\"[^>]*>([\\s\\S]*?)</a>",
            RegexOption.IGNORE_CASE
        )
        val jobs = mutableListOf<DiscoveredJob>()
        val seenIds = mutableSetOf<String>()

        for (match in resultAnchorRegex.findAll(resp.body)) {
            val rawHref = match.groupValues[1].replace("&amp;", "&")
            val decodedUrl = extractDuckDuckGoTargetUrl(rawHref)
            if (decodedUrl.isBlank() || !urlFilter(decodedUrl)) continue

            val title = stripHtml(match.groupValues[2])
            if (title.isBlank()) continue

            val tail = resp.body.substring(
                match.range.last + 1,
                minOf(resp.body.length, match.range.last + 900)
            )
            val snippet = stripHtml(snippetRegex.find(tail)?.groupValues?.get(1).orEmpty())

            val job = buildIndexedJob(
                rawTitle = title,
                url = decodedUrl,
                snippet = snippet,
                provider = provider,
                boardSlug = boardSlug,
                roleQuery = roleQuery,
                country = country
            )
            if (job != null && seenIds.add(job.externalId)) {
                jobs.add(job)
            }
        }
        return jobs
    }

    private fun extractDuckDuckGoTargetUrl(href: String): String {
        val uddg = Regex("[?&]uddg=([^&]+)").find(href)?.groupValues?.get(1)
        val candidate = if (!uddg.isNullOrBlank()) {
            runCatching { URLDecoder.decode(uddg, StandardCharsets.UTF_8.name()) }.getOrDefault(href)
        } else {
            href
        }
        return if (candidate.startsWith("//")) "https:$candidate" else candidate
    }

    private fun buildIndexedJob(
        rawTitle: String,
        url: String,
        snippet: String,
        provider: AtsProvider,
        boardSlug: String,
        roleQuery: String,
        country: TargetCountry
    ): DiscoveredJob? {
        val cleaned = rawTitle
            .replace(Regex("\\s*[|\\-]\\s*(?:Indeed(?:\\.com|\\.co\\.uk|\\.ca|\\.in)?|Naukri\\.com|Naukri)\\s*$", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleaned.length < 4) return null

        val parts = cleaned.split(" - ").map { it.trim() }.filter { it.isNotEmpty() }
        val title = parts.firstOrNull().orEmpty().ifBlank { cleaned }
        val fallbackCompany = if (provider == AtsProvider.NAUKRI) "Employer on Naukri" else "Employer on Indeed"
        val company = parts.getOrNull(1)?.take(80).orEmpty().ifBlank { fallbackCompany }
        val defaultLocation = when {
            country != TargetCountry.WORLDWIDE -> country.searchLocation
            provider == AtsProvider.NAUKRI -> "India"
            else -> "Flexible"
        }
        val location = parts.drop(2).joinToString(" - ").take(80).ifBlank { defaultLocation }

        val externalId = if (provider == AtsProvider.NAUKRI) {
            val id = extractNaukriJobId(url) ?: url.hashCode().toUInt().toString()
            "nk_$id"
        } else {
            val jk = Regex("[?&](?:jk|fccid)=([a-zA-Z0-9_-]+)").find(url)?.groupValues?.get(1)
                ?: url.hashCode().toUInt().toString()
            "in_$jk"
        }

        val fullDesc = buildString {
            append("$title at $company")
            append("\nLocation: $location")
            if (snippet.isNotBlank()) {
                append("\n\n")
                append(snippet)
            }
            append("\nSource: ${provider.label}")
        }

        return DiscoveredJob(
            externalId = externalId,
            companyName = company,
            boardSlug = boardSlug,
            provider = provider,
            title = title,
            location = location,
            department = roleQuery,
            url = url,
            descriptionText = fullDesc,
            needsFullDescription = snippet.length < 220
        )
    }

    private fun fetchGreenhouse(company: TargetCompany): List<DiscoveredJob> {
        val slug = company.boardSlug.trim()
        val url = "https://boards-api.greenhouse.io/v1/boards/$slug/jobs?content=true"
        val body = executeGet(url)
        val root = JSONObject(body)
        val jobsArray = root.optJSONArray("jobs") ?: JSONArray()
        val result = mutableListOf<DiscoveredJob>()
        for (i in 0 until jobsArray.length()) {
            val obj = jobsArray.optJSONObject(i) ?: continue
            val id = obj.optLong("id", i.toLong()).toString()
            val title = obj.optString("title").trim()
            if (title.isBlank()) continue
            val locationObj = obj.optJSONObject("location")
            val location = locationObj?.optString("name").orEmpty().ifBlank { "Flexible" }
            val depts = obj.optJSONArray("departments")
            val dept = if (depts != null && depts.length() > 0) {
                depts.optJSONObject(0)?.optString("name").orEmpty()
            } else ""
            val jobUrl = obj.optString("absolute_url")
            val contentHtml = obj.optString("content")
            val plain = stripHtml(contentHtml).ifBlank { "$title at ${company.companyName} ($location)" }

            result.add(
                DiscoveredJob(
                    externalId = "gh_${slug}_$id",
                    companyName = company.companyName,
                    boardSlug = slug,
                    provider = AtsProvider.GREENHOUSE,
                    title = title,
                    location = location,
                    department = dept,
                    url = jobUrl,
                    descriptionText = plain
                )
            )
        }
        return result
    }

    private fun fetchLever(company: TargetCompany): List<DiscoveredJob> {
        val slug = company.boardSlug.trim()
        val url = "https://api.lever.co/v0/postings/$slug?mode=json"
        val body = executeGet(url)
        val jobsArray = JSONArray(body)
        val result = mutableListOf<DiscoveredJob>()
        for (i in 0 until jobsArray.length()) {
            val obj = jobsArray.optJSONObject(i) ?: continue
            val id = obj.optString("id", i.toString())
            val title = obj.optString("text").trim()
            if (title.isBlank()) continue
            val categories = obj.optJSONObject("categories")
            val location = categories?.optString("location").orEmpty().ifBlank { "Flexible" }
            val dept = categories?.optString("department").orEmpty()
                .ifBlank { categories?.optString("team").orEmpty() }
            val jobUrl = obj.optString("hostedUrl").ifBlank { obj.optString("applyUrl") }
            val descPlain = obj.optString("descriptionPlain").ifBlank { stripHtml(obj.optString("description")) }
            val lists = obj.optJSONArray("lists")
            val extra = buildString {
                append(descPlain)
                if (lists != null) {
                    for (j in 0 until lists.length()) {
                        val listObj = lists.optJSONObject(j) ?: continue
                        append("\n\n")
                        append(listObj.optString("text"))
                        append("\n")
                        append(stripHtml(listObj.optString("content")))
                    }
                }
            }.trim()

            result.add(
                DiscoveredJob(
                    externalId = "lv_${slug}_$id",
                    companyName = company.companyName,
                    boardSlug = slug,
                    provider = AtsProvider.LEVER,
                    title = title,
                    location = location,
                    department = dept,
                    url = jobUrl,
                    descriptionText = extra.ifBlank { "$title at ${company.companyName}" }
                )
            )
        }
        return result
    }

    private fun fetchAshby(company: TargetCompany): List<DiscoveredJob> {
        val slug = company.boardSlug.trim()
        val url = "https://api.ashbyhq.com/posting-api/job-board/$slug"
        val body = executeGet(url)
        val root = JSONObject(body)
        val jobsArray = root.optJSONArray("jobs") ?: JSONArray()
        val result = mutableListOf<DiscoveredJob>()
        for (i in 0 until jobsArray.length()) {
            val obj = jobsArray.optJSONObject(i) ?: continue
            val id = obj.optString("id", i.toString())
            val title = obj.optString("title").trim()
            if (title.isBlank()) continue
            val location = obj.optString("location").ifBlank { "Flexible" }
            val dept = obj.optString("department").ifBlank { obj.optString("team") }
            val jobUrl = obj.optString("jobUrl").ifBlank { obj.optString("applyUrl") }
            val descPlain = obj.optString("descriptionPlain")
                .ifBlank { stripHtml(obj.optString("descriptionHtml")) }

            result.add(
                DiscoveredJob(
                    externalId = "ab_${slug}_$id",
                    companyName = company.companyName,
                    boardSlug = slug,
                    provider = AtsProvider.ASHBY,
                    title = title,
                    location = location,
                    department = dept,
                    url = jobUrl,
                    descriptionText = descPlain.ifBlank { "$title at ${company.companyName}" }
                )
            )
        }
        return result
    }

    private data class RawHttpResponse(val code: Int, val body: String)

    private fun executeRawGet(url: String, accept: String, userAgent: String): RawHttpResponse {
        val req = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("User-Agent", userAgent)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            return RawHttpResponse(resp.code, resp.body?.string().orEmpty())
        }
    }

    private fun executeNaukriGet(url: String, referer: String = "https://www.naukri.com/"): RawHttpResponse {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("appid", "109")
            .header("systemid", "109")
            .header("clientId", "d3skt0p")
            .header("gid", "LOCATION,INDUSTRY,EDUCATION,FAREA_ROLE")
            .header("Referer", referer)
            .header("User-Agent", DESKTOP_BROWSER_UA)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            return RawHttpResponse(resp.code, resp.body?.string().orEmpty())
        }
    }

    private fun executeGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("ATS board returned HTTP ${resp.code}")
            }
            return resp.body?.string() ?: throw IllegalStateException("Empty response from ATS board")
        }
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun stripHtml(html: String): String {
        if (html.isBlank()) return ""
        val withoutNonVisible = html
            .replace(Regex("<!--[\\s\\S]*?-->"), " ")
            .replace(Regex("<head\\b[^>]*>[\\s\\S]*?</head>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<style\\b[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<script\\b[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<noscript\\b[^>]*>[\\s\\S]*?</noscript>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<svg\\b[^>]*>[\\s\\S]*?</svg>", RegexOption.IGNORE_CASE), " ")
        val decoded = HtmlCompat.fromHtml(withoutNonVisible, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
        return decoded
            .replace("\uFFFC", " ")
            .replace("\u00A0", " ")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun scrubCssNoise(text: String): String {
        if (text.isBlank()) return ""
        // Strip residual CSS rules if a page/reader leaked inline stylesheet text
        return text
            .replace(Regex("(?:^|\\n|\\s)[@.#a-zA-Z0-9_-][@.#a-zA-Z0-9_\\s,>+~:*\\[\\]()=\"'-]{1,120}\\{[^}\\n]{1,600}\\}"), " ")
            .replace("\uFFFC", " ")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun looksMostlyCss(text: String): Boolean {
        val sample = text.take(1500)
        val braces = sample.count { it == '{' || it == '}' }
        val colons = sample.count { it == ':' }
        val semicolons = sample.count { it == ';' }
        return braces >= 6 && colons >= 6 && semicolons >= 4
    }

    private fun isJunkOrBlockedPage(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 220 || looksMostlyCss(trimmed)) return true
        val lower = trimmed.lowercase()
        val junkMarkers = listOf(
            "please rotate your device",
            "do not support landscape mode",
            "use the app in portrait mode",
            "enable javascript and cookies",
            "please enable javascript",
            "just a moment...",
            "verify you are human",
            "access denied",
            "request blocked"
        )
        return junkMarkers.any { lower.contains(it) } && trimmed.length < 900
    }
}
