package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AtsPdfEngine
import com.example.model.ApplicationStatus
import com.example.model.JobApplication
import com.example.model.MasterProfile
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.TailorUiState
import com.example.ui.viewmodel.TailorViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TailorReviewWorkspace(
    state: TailorUiState,
    app: JobApplication,
    masterProfile: MasterProfile?,
    viewModel: TailorViewModel,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = LocalSemanticColors.current
    var selectedSubTab by remember { mutableIntStateOf(0) }

    var editingSummary by remember { mutableStateOf<String?>(null) }
    var editingBullet by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }
    var addingBulletForExp by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var editingSkillGroup by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var showAddSkillGroup by remember { mutableStateOf(false) }
    var editingCoverLetter by remember { mutableStateOf<String?>(null) }
    var copilotNotes by remember(app.id) { mutableStateOf(app.notes) }

    Column(modifier = modifier.fillMaxSize()) {
        // Header bar
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = app.roleTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = app.companyName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = viewModel::resetToInput,
                        modifier = Modifier.testTag("new_jd_button")
                    ) {
                        Text("New JD")
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = "${app.fitScoreInt}% FIT",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = if (app.verificationPassed) semantic.verifiedContainer else semantic.warningContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (app.verificationPassed) Icons.Default.Verified else Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = if (app.verificationPassed) semantic.verified else semantic.warning,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (app.verificationPassed) "Verified • Timeline & ATS OK" else "${app.verificationViolations.size} Audit Note(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (app.verificationPassed) semantic.verified else semantic.warning
                            )
                        }
                    }
                }
            }
        }

        PrimaryTabRow(selectedTabIndex = selectedSubTab) {
            Tab(
                selected = selectedSubTab == 0,
                onClick = { selectedSubTab = 0 },
                text = { Text("Diff & Edit") }
            )
            Tab(
                selected = selectedSubTab == 1,
                onClick = { selectedSubTab = 1 },
                text = { Text("PDF (${state.pdfPageCount}p)") }
            )
            Tab(
                selected = selectedSubTab == 2,
                onClick = { selectedSubTab = 2 },
                text = { Text("Cover & Apply") }
            )
        }

        when (selectedSubTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!app.verificationPassed && app.verificationViolations.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = semantic.warningContainer),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Verifier Notes", style = MaterialTheme.typography.titleSmall)
                                    app.verificationViolations.forEach { v ->
                                        Text("• $v", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }

                    // Keywords & Gaps
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Matched JD Keywords", style = MaterialTheme.typography.titleSmall)
                                    OutlinedButton(
                                        onClick = { viewModel.boostResumeWithKeywords(context.applicationContext) },
                                        enabled = !state.isBoosting,
                                        modifier = Modifier.testTag("boost_keywords_button")
                                    ) {
                                        if (state.isBoosting) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Optimizing...")
                                        } else {
                                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Boost Keywords & Points")
                                        }
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    app.matchedKeywords.forEach { kw ->
                                        Surface(
                                            color = semantic.verifiedContainer,
                                            shape = MaterialTheme.shapes.extraSmall
                                        ) {
                                            Text(
                                                text = kw,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.verified,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                if (app.missingRequirements.isNotEmpty()) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Text("Non-Skill Gaps Noted", style = MaterialTheme.typography.titleSmall)
                                    app.missingRequirements.forEach { gap ->
                                        Text(
                                            text = "• $gap",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Tailored Summary
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Tailored Summary", style = MaterialTheme.typography.titleSmall)
                                    IconButton(
                                        onClick = { editingSummary = app.tailoredSummary },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit summary")
                                    }
                                }
                                Text(app.tailoredSummary, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    // Skills Enriched & Reordered
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Tailored & Enriched Skills", style = MaterialTheme.typography.titleSmall)
                                    TextButton(
                                        onClick = { showAddSkillGroup = true },
                                        modifier = Modifier.testTag("add_skill_group_button")
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Add Skill Group")
                                    }
                                }
                                app.tailoredSkillGroups.forEachIndexed { idx, group ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(group.category, style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                group.items.joinToString(", "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { editingSkillGroup = idx to group.items.joinToString(", ") },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit ${group.category}")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Side-by-side Diff per Experience Bullet
                    app.tailoredExperience.forEachIndexed { expIdx, exp ->
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = MaterialTheme.shapes.large
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "${exp.role} — ${exp.company}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${exp.location} | ${exp.startDate} – ${exp.endDate}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    exp.bullets.forEachIndexed { bIdx, bullet ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                    MaterialTheme.shapes.medium
                                                )
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (bullet.originalBullet.isNotBlank()) {
                                                Text(
                                                    text = "MASTER BASELINE: ${bullet.originalBullet}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                                    shape = MaterialTheme.shapes.extraSmall
                                                ) {
                                                    Text(
                                                        text = "ADDED FOR TARGET ROLE",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "ATS-OPTIMIZED (${bullet.tailoredBullet.length} chars)",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Text(
                                                        text = bullet.tailoredBullet,
                                                        style = MaterialTheme.typography.bodyMedium
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        editingBullet = Triple(expIdx, bIdx, bullet.tailoredBullet)
                                                    },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(Icons.Default.Edit, contentDescription = "Edit bullet")
                                                }
                                            }
                                        }
                                    }
                                    TextButton(
                                        onClick = { addingBulletForExp = expIdx to exp.role },
                                        modifier = Modifier
                                            .align(Alignment.End)
                                            .testTag("add_bullet_button_$expIdx")
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Add Point")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = state.targetPageCount == 1,
                                onClick = { viewModel.setTargetPageCount(1, context.applicationContext) },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                modifier = Modifier.testTag("preview_page_count_1")
                            ) {
                                Text("1 Page")
                            }
                            SegmentedButton(
                                selected = state.targetPageCount == 2,
                                onClick = { viewModel.setTargetPageCount(2, context.applicationContext) },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                modifier = Modifier.testTag("preview_page_count_2")
                            ) {
                                Text("2 Pages")
                            }
                        }
                    }

                    item {
                        val isOverTarget = state.pdfPageCount > state.targetPageCount
                        val canExpandToTwo = state.targetPageCount == 2 && state.pdfPageCount < 2
                        val containerColor = when {
                            isOverTarget -> semantic.warningContainer
                            canExpandToTwo -> MaterialTheme.colorScheme.secondaryContainer
                            else -> semantic.verifiedContainer
                        }
                        val statusText = when {
                            isOverTarget -> "${state.pdfPageCount} Pages — Exceeds ${state.targetPageCount}-Page Target"
                            canExpandToTwo -> "${state.pdfPageCount} / 2 Pages — Room to Expand"
                            else -> "${state.pdfPageCount} / ${state.targetPageCount} Page${if (state.targetPageCount > 1) "s" else ""} — ATS Ready"
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = containerColor),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (isOverTarget) Icons.Default.WarningAmber else Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (isOverTarget) semantic.warning else semantic.verified
                                    )
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                if (isOverTarget) {
                                    Button(
                                        onClick = { viewModel.fitToTargetPages(context.applicationContext, state.targetPageCount) },
                                        modifier = Modifier.testTag("auto_fit_pdf_button")
                                    ) {
                                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Fit to ${state.targetPageCount}p")
                                    }
                                } else if (canExpandToTwo) {
                                    Button(
                                        onClick = { viewModel.fitToTargetPages(context.applicationContext, 2) },
                                        modifier = Modifier.testTag("expand_2p_pdf_button")
                                    ) {
                                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Expand to 2p")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    state.pdfFile?.let {
                                        AtsPdfEngine.sharePdf(context, it, app.roleTitle, app.companyName)
                                    }
                                },
                                enabled = state.pdfFile != null,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_pdf_button")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share PDF")
                            }

                            OutlinedButton(
                                onClick = {
                                    state.pdfFile?.let { AtsPdfEngine.openPdfExternally(context, it) }
                                },
                                enabled = state.pdfFile != null,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_pdf_button")
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open PDF")
                            }
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = {
                                val md = AtsPdfEngine.toPlainMarkdown(
                                    masterProfile ?: MasterProfile(userId = app.userId),
                                    app
                                )
                                copyText(context, "Tailored Resume", md)
                                onShowMessage("Copied Markdown resume to clipboard")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("copy_markdown_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Copy Markdown / Plain Text Resume")
                        }
                    }

                    state.pdfBitmaps.forEachIndexed { idx, bmp ->
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                                    .background(Color.White, MaterialTheme.shapes.medium)
                                    .padding(4.dp)
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Generated ATS resume page ${idx + 1}",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(612f / 792f),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Cover Letter
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Tailored Cover Letter", style = MaterialTheme.typography.titleMedium)
                                    Row {
                                        IconButton(
                                            onClick = { editingCoverLetter = app.coverLetter },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit cover letter")
                                        }
                                        IconButton(
                                            onClick = {
                                                copyText(context, "Cover Letter", app.coverLetter)
                                                onShowMessage("Cover letter copied")
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy cover letter")
                                        }
                                    }
                                }
                                Text(app.coverLetter, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    // HITL Application Copilot
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("HITL Application Copilot", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Open the job portal in your browser, tap snippets below to copy answers in 1 tap, then log your submission.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (app.jobUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(app.jobUrl))
                                            context.startActivity(intent)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("open_job_portal_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Open Application Portal")
                                    }
                                }

                                Text("1-Tap Quick Copy Snippets", style = MaterialTheme.typography.labelLarge)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    masterProfile?.let { p ->
                                        if (p.email.isNotBlank()) {
                                            QuickCopyChip("Email", p.email, context, onShowMessage)
                                        }
                                        if (p.phone.isNotBlank()) {
                                            QuickCopyChip("Phone", p.phone, context, onShowMessage)
                                        }
                                        if (p.linkedinUrl.isNotBlank()) {
                                            QuickCopyChip("LinkedIn", p.linkedinUrl, context, onShowMessage)
                                        }
                                        if (p.githubUrl.isNotBlank()) {
                                            QuickCopyChip("GitHub", p.githubUrl, context, onShowMessage)
                                        }
                                        if (p.portfolioUrl.isNotBlank()) {
                                            QuickCopyChip("Portfolio", p.portfolioUrl, context, onShowMessage)
                                        }
                                        p.faqs.forEach { faq ->
                                            QuickCopyChip(faq.question, faq.answer, context, onShowMessage)
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = copilotNotes,
                                    onValueChange = { copilotNotes = it },
                                    label = { Text("Submission Notes (optional)") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Button(
                                    onClick = { viewModel.markAsApplied(copilotNotes) },
                                    enabled = !state.isSaving,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("mark_applied_button")
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        if (app.applicationStatus == ApplicationStatus.APPLIED) "Logged as Applied"
                                        else "Mark as Applied"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingSummary?.let { draft ->
        InlineTextEditDialog(
            title = "Edit Tailored Summary",
            initialValue = draft,
            onDismiss = { editingSummary = null },
            onConfirm = { newVal ->
                viewModel.updateSummaryInline(context.applicationContext, newVal)
                editingSummary = null
            }
        )
    }

    editingBullet?.let { (expIdx, bIdx, draft) ->
        InlineTextEditDialog(
            title = "Edit Tailored Bullet",
            initialValue = draft,
            onDismiss = { editingBullet = null },
            onConfirm = { newVal ->
                viewModel.updateBulletInline(context.applicationContext, expIdx, bIdx, newVal)
                editingBullet = null
            }
        )
    }

    editingSkillGroup?.let { (idx, csv) ->
        InlineTextEditDialog(
            title = "Edit Skills (comma-separated)",
            initialValue = csv,
            onDismiss = { editingSkillGroup = null },
            onConfirm = { newVal ->
                viewModel.updateSkillGroupInline(context.applicationContext, idx, newVal)
                editingSkillGroup = null
            }
        )
    }

    editingCoverLetter?.let { draft ->
        InlineTextEditDialog(
            title = "Edit Cover Letter",
            initialValue = draft,
            onDismiss = { editingCoverLetter = null },
            onConfirm = { newVal ->
                viewModel.updateCoverLetterInline(newVal)
                editingCoverLetter = null
            }
        )
    }

    addingBulletForExp?.let { (expIdx, roleTitle) ->
        InlineTextEditDialog(
            title = "Add Resume Point ($roleTitle)",
            initialValue = "",
            onDismiss = { addingBulletForExp = null },
            onConfirm = { newVal ->
                viewModel.addBulletInline(context.applicationContext, expIdx, newVal)
                addingBulletForExp = null
            }
        )
    }

    if (showAddSkillGroup) {
        AddSkillGroupDialog(
            onDismiss = { showAddSkillGroup = false },
            onConfirm = { category, itemsCsv ->
                viewModel.addSkillGroupInline(context.applicationContext, category, itemsCsv)
                showAddSkillGroup = false
            }
        )
    }
}

@Composable
private fun QuickCopyChip(
    label: String,
    value: String,
    context: Context,
    onShowMessage: (String) -> Unit
) {
    AssistChip(
        onClick = {
            copyText(context, label, value)
            onShowMessage("Copied $label")
        },
        label = { Text(label) },
        leadingIcon = {
            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    )
}

@Composable
private fun InlineTextEditDialog(
    title: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(value) }) { Text("Save & Update PDF") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddSkillGroupDialog(
    onDismiss: () -> Unit,
    onConfirm: (category: String, itemsCsv: String) -> Unit
) {
    var category by remember { mutableStateOf("") }
    var itemsCsv by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Skill Group", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category (e.g. Cloud & DevOps)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = itemsCsv,
                    onValueChange = { itemsCsv = it },
                    label = { Text("Skills (comma-separated)") },
                    placeholder = { Text("Kubernetes, Terraform, AWS ECS") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(category, itemsCsv) },
                enabled = category.isNotBlank() && itemsCsv.isNotBlank()
            ) {
                Text("Add & Update PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
