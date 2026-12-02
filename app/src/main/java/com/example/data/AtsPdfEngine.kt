package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.model.JobApplication
import com.example.model.MasterProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class PdfCompileResult(
    val file: File,
    val pageCount: Int,
    val previewBitmaps: List<Bitmap>
)

object AtsPdfEngine {
    private const val PAGE_WIDTH = 612   // US Letter 8.5 in @ 72pt
    private const val PAGE_HEIGHT = 792  // US Letter 11 in @ 72pt
    private const val MARGIN_X = 38f
    private const val MARGIN_TOP = 34f
    private const val MARGIN_BOTTOM = 34f
    private const val CONTENT_WIDTH = (PAGE_WIDTH - MARGIN_X * 2).toInt()

    suspend fun compileAndPreview(
        context: Context,
        profile: MasterProfile,
        application: JobApplication,
        targetPages: Int = 1
    ): Result<PdfCompileResult> = withContext(Dispatchers.IO) {
        try {
            val isTwoPage = targetPages >= 2
            val marginX = if (isTwoPage) 42f else MARGIN_X
            val marginTop = if (isTwoPage) 36f else MARGIN_TOP
            val marginBottom = if (isTwoPage) 40f else MARGIN_BOTTOM
            val contentWidth = (PAGE_WIDTH - marginX * 2).toInt()
            val lineSpacing = if (isTwoPage) 2.1f else 1.35f
            val bulletGap = if (isTwoPage) 3.2f else 1.9f
            val sectionTopGap = if (isTwoPage) 10f else 7f

            val dir = File(context.cacheDir, "resumes").apply { mkdirs() }
            val safeCompany = application.companyName.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24)
            val safeRole = application.roleTitle.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24)
            val outFile = File(dir, "resume_${safeCompany}_${safeRole}.pdf")

            val document = PdfDocument()
            var pageNumber = 1
            var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            var canvas = page.canvas
            var y = marginTop

            val inkColor = Color.rgb(20, 24, 33)
            val mutedColor = Color.rgb(75, 85, 99)
            val ruleColor = Color.rgb(55, 65, 81)

            val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkColor
                textSize = if (isTwoPage) 18.5f else 17f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val contactPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = mutedColor
                textSize = if (isTwoPage) 8.9f else 8.4f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkColor
                textSize = if (isTwoPage) 10.4f else 9.8f
                letterSpacing = 0.04f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ruleColor
                strokeWidth = 0.7f
            }
            val boldBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkColor
                textSize = if (isTwoPage) 9.7f else 9.1f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkColor
                textSize = if (isTwoPage) 9.5f else 8.9f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val metaRightPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = mutedColor
                textSize = if (isTwoPage) 8.9f else 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }

            val displayName = profile.fullName.ifBlank { "Candidate Name" }

            fun drawFooterIfNeeded() {
                if (pageNumber > 1) {
                    val footerText = "$displayName  •  Page $pageNumber"
                    val footerWidth = contactPaint.measureText(footerText)
                    canvas.drawText(footerText, PAGE_WIDTH - marginX - footerWidth, PAGE_HEIGHT - 18f, contactPaint)
                }
            }

            fun ensureSpace(neededHeight: Float) {
                if (y + neededHeight > PAGE_HEIGHT - marginBottom) {
                    drawFooterIfNeeded()
                    document.finishPage(page)
                    pageNumber += 1
                    page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                    canvas = page.canvas
                    y = marginTop
                }
            }

            fun drawStaticLayout(text: CharSequence, paint: TextPaint, x: Float, width: Int, spacingAdd: Float = lineSpacing) {
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(40))
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(spacingAdd, 1.0f)
                    .setIncludePad(false)
                    .build()
                ensureSpace(layout.height.toFloat())
                canvas.save()
                canvas.translate(x, y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height
            }

            fun boldPrefixText(prefix: String, rest: String): CharSequence {
                if (prefix.isBlank()) return rest
                return android.text.SpannableStringBuilder().apply {
                    append(prefix)
                    setSpan(
                        android.text.style.StyleSpan(Typeface.BOLD),
                        0,
                        prefix.length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    append(rest)
                }
            }

            fun drawSectionHeader(title: String) {
                ensureSpace(22f)
                y += sectionTopGap
                canvas.drawText(title.uppercase(), marginX, y + 9f, sectionPaint)
                y += 12.5f
                canvas.drawLine(marginX, y, PAGE_WIDTH - marginX, y, rulePaint)
                y += 5f
            }

            // Header Name Centered
            val nameWidth = namePaint.measureText(displayName)
            canvas.drawText(displayName, (PAGE_WIDTH - nameWidth) / 2f, y + 14f, namePaint)
            y += 20f

            // Contact Line Centered
            val contactParts = listOfNotNull(
                profile.location.takeIf { it.isNotBlank() },
                profile.phone.takeIf { it.isNotBlank() },
                profile.email.takeIf { it.isNotBlank() },
                profile.linkedinUrl.takeIf { it.isNotBlank() }?.removePrefix("https://")?.removePrefix("http://"),
                profile.githubUrl.takeIf { it.isNotBlank() }?.removePrefix("https://")?.removePrefix("http://"),
                profile.portfolioUrl.takeIf { it.isNotBlank() }?.removePrefix("https://")?.removePrefix("http://")
            )
            val contactLine = contactParts.joinToString("  |  ")
            if (contactLine.isNotBlank()) {
                val contactLayout = StaticLayout.Builder.obtain(contactLine, 0, contactLine.length, contactPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setIncludePad(false)
                    .build()
                canvas.save()
                canvas.translate(marginX, y)
                contactLayout.draw(canvas)
                canvas.restore()
                y += contactLayout.height + 2.5f
            }

            // Summary
            val summary = application.tailoredSummary.ifBlank { profile.baseSummary }
            if (summary.isNotBlank()) {
                drawSectionHeader("Professional Summary")
                drawStaticLayout(summary, bodyPaint, marginX, contentWidth)
                y += 2f
            }

            // Technical Skills
            val skillGroups = application.tailoredSkillGroups.ifEmpty { profile.skillGroups }
            if (skillGroups.isNotEmpty()) {
                drawSectionHeader("Technical Skills")
                for (group in skillGroups) {
                    val text = if (group.category.isNotBlank()) {
                        boldPrefixText("${group.category}: ", group.items.joinToString(", "))
                    } else {
                        group.items.joinToString(", ")
                    }
                    drawStaticLayout(text, bodyPaint, marginX, contentWidth)
                    y += if (isTwoPage) 2.8f else 2f
                }
            }

            // Experience
            if (application.tailoredExperience.isNotEmpty()) {
                drawSectionHeader("Experience")
                for (job in application.tailoredExperience) {
                    ensureSpace(28f)
                    val leftHeader = "${job.role} — ${job.company}"
                    val rightHeader = listOfNotNull(
                        job.location.takeIf { it.isNotBlank() },
                        listOf(job.startDate, job.endDate).filter { it.isNotBlank() }.joinToString(" – ")
                    ).joinToString(" | ")
                    val rightWidth = metaRightPaint.measureText(rightHeader)
                    val leftWidth = (contentWidth - rightWidth - 10f).toInt().coerceAtLeast(120)

                    val leftLayout = StaticLayout.Builder.obtain(leftHeader, 0, leftHeader.length, boldBodyPaint, leftWidth)
                        .setIncludePad(false)
                        .build()
                    canvas.save()
                    canvas.translate(marginX, y)
                    leftLayout.draw(canvas)
                    canvas.restore()
                    canvas.drawText(rightHeader, PAGE_WIDTH - marginX - rightWidth, y + 8.5f, metaRightPaint)
                    y += leftLayout.height + 2.5f

                    for (bullet in job.bullets) {
                        val bulletText = bullet.tailoredBullet.trim()
                        if (bulletText.isNotEmpty()) {
                            ensureSpace(14f)
                            canvas.drawText("•", marginX + 6f, y + 8.5f, bodyPaint)
                            drawStaticLayout(bulletText, bodyPaint, marginX + 16f, contentWidth - 16)
                            y += bulletGap
                        }
                    }
                    y += if (isTwoPage) 5.5f else 3.5f
                }
            }

            // Projects
            if (application.tailoredProjects.isNotEmpty()) {
                drawSectionHeader("Selected Projects")
                for (proj in application.tailoredProjects) {
                    val text = if (proj.name.isNotBlank()) {
                        boldPrefixText("${proj.name}: ", proj.description)
                    } else {
                        proj.description
                    }
                    drawStaticLayout(text, bodyPaint, marginX, contentWidth)
                    y += if (isTwoPage) 3.2f else 2.2f
                }
            }

            // Education
            if (profile.education.isNotEmpty()) {
                drawSectionHeader("Education")
                for (edu in profile.education) {
                    ensureSpace(18f)
                    val leftEdu = buildString {
                        append(edu.degree)
                        if (edu.institution.isNotBlank()) append(", ${edu.institution}")
                        if (edu.details.isNotBlank()) append(" — ${edu.details}")
                    }
                    val rightWidth = metaRightPaint.measureText(edu.dates)
                    val leftWidth = (contentWidth - rightWidth - 10f).toInt().coerceAtLeast(120)
                    val leftLayout = StaticLayout.Builder.obtain(leftEdu, 0, leftEdu.length, bodyPaint, leftWidth)
                        .setIncludePad(false)
                        .build()
                    canvas.save()
                    canvas.translate(marginX, y)
                    leftLayout.draw(canvas)
                    canvas.restore()
                    canvas.drawText(edu.dates, PAGE_WIDTH - marginX - rightWidth, y + 8.5f, metaRightPaint)
                    y += leftLayout.height + 3f
                }
            }

            drawFooterIfNeeded()
            document.finishPage(page)
            FileOutputStream(outFile).use { fos ->
                document.writeTo(fos)
            }
            document.close()

            val bitmaps = renderBitmaps(outFile)
            Result.success(PdfCompileResult(file = outFile, pageCount = pageNumber, previewBitmaps = bitmaps))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun renderBitmaps(pdfFile: File): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { p ->
                        val width = (p.width * 2).coerceAtMost(1224)
                        val height = (p.height * 2).coerceAtMost(1584)
                        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmaps.add(bmp)
                    }
                }
            }
        }
        return bitmaps
    }

    fun sharePdf(context: Context, file: File, roleTitle: String, companyName: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Resume - $roleTitle at $companyName")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ATS Resume PDF"))
    }

    fun openPdfExternally(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open PDF"))
    }

    fun toPlainMarkdown(profile: MasterProfile, app: JobApplication): String = buildString {
        appendLine("# ${profile.fullName}")
        val links = listOfNotNull(
            profile.location.takeIf { it.isNotBlank() },
            profile.phone.takeIf { it.isNotBlank() },
            profile.email.takeIf { it.isNotBlank() },
            profile.linkedinUrl.takeIf { it.isNotBlank() },
            profile.githubUrl.takeIf { it.isNotBlank() }
        )
        appendLine(links.joinToString(" | "))
        appendLine()
        val summary = app.tailoredSummary.ifBlank { profile.baseSummary }
        if (summary.isNotBlank()) {
            appendLine("## Professional Summary")
            appendLine(summary)
            appendLine()
        }
        val skills = app.tailoredSkillGroups.ifEmpty { profile.skillGroups }
        if (skills.isNotEmpty()) {
            appendLine("## Technical Skills")
            skills.forEach { appendLine("- **${it.category}:** ${it.items.joinToString(", ")}") }
            appendLine()
        }
        if (app.tailoredExperience.isNotEmpty()) {
            appendLine("## Experience")
            app.tailoredExperience.forEach { job ->
                appendLine("### ${job.role} — ${job.company} (${job.startDate} – ${job.endDate})")
                job.bullets.forEach { appendLine("- ${it.tailoredBullet}") }
                appendLine()
            }
        }
        if (app.tailoredProjects.isNotEmpty()) {
            appendLine("## Selected Projects")
            app.tailoredProjects.forEach { appendLine("- **${it.name}:** ${it.description}") }
            appendLine()
        }
        if (profile.education.isNotEmpty()) {
            appendLine("## Education")
            profile.education.forEach { appendLine("- **${it.degree}**, ${it.institution} (${it.dates})") }
        }
    }.trim()
}
