package com.example.data

import android.util.Log
import androidx.core.text.HtmlCompat
import com.example.model.AtsProvider
import com.example.model.DiscoveredJob
import com.example.model.TargetCompany
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "AtsBoardClient"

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
                }
                Result.success(jobs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed fetching ${company.provider} board for ${company.boardSlug}", e)
                Result.failure(e)
            }
        }

    suspend fun fetchJobDescriptionFromUrl(rawUrl: String): Result<String> =
        withContext(Dispatchers.IO) {
            val trimmed = rawUrl.trim()
            if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid https:// job URL"))
            }
            try {
                // First attempt clean Markdown extraction via Jina Reader
                val jinaRequest = Request.Builder()
                    .url("https://r.jina.ai/$trimmed")
                    .header("Accept", "text/plain")
                    .build()

                httpClient.newCall(jinaRequest).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty().trim()
                        if (body.length > 120) {
                            return@withContext Result.success(body.take(15000))
                        }
                    }
                }

                // Fallback: direct fetch + HTML strip
                val directRequest = Request.Builder()
                    .url(trimmed)
                    .header("User-Agent", "Mozilla/5.0 (Android) ApplyPilot/1.0")
                    .build()

                httpClient.newCall(directRequest).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Could not load URL (HTTP ${resp.code}). Try pasting the JD text directly.")
                        )
                    }
                    val html = resp.body?.string().orEmpty()
                    val plain = stripHtml(html)
                    if (plain.length < 80) {
                        return@withContext Result.failure(
                            IllegalStateException("Page returned limited text (may require login or JS). Paste the JD text directly.")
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

    private fun stripHtml(html: String): String {
        if (html.isBlank()) return ""
        val decoded = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
        return decoded
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
