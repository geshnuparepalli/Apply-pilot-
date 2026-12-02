package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.TailorPipelineStage
import com.example.ui.viewmodel.TailorViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TailorScreen(
    viewModel: TailorViewModel,
    onGoToProfile: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val masterProfile by viewModel.masterProfile.collectAsStateWithLifecycle()

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
        ) {
            if (!uiState.bannerMessage.isNullOrBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = uiState.bannerMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = viewModel::clearBanner) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }

            val activeApp = uiState.activeApplication
            if (uiState.stage == TailorPipelineStage.Ready && activeApp != null) {
                TailorReviewWorkspace(
                    state = uiState,
                    app = activeApp,
                    masterProfile = masterProfile,
                    viewModel = viewModel,
                    onShowMessage = onShowMessage
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Tailor Studio",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Paste a Job URL or Description to craft a high-scoring, keyword-optimized ATS resume.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (masterProfile?.isSubstantial != true) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = LocalSemanticColors.current.warningContainer
                            ),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Your Master Profile is empty. Add your experience or load a sample profile first.",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onGoToProfile) {
                                    Text("Setup")
                                }
                            }
                        }
                    }

                    // Resume Length Selector (1 Page vs 2 Pages)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Target Resume Length",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (uiState.targetPageCount >= 2) "Comprehensive" else "Concise",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = uiState.targetPageCount == 1,
                                    onClick = { viewModel.setTargetPageCount(1) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    modifier = Modifier.testTag("page_count_1_button")
                                ) {
                                    Text("1 Page (Focused)")
                                }
                                SegmentedButton(
                                    selected = uiState.targetPageCount == 2,
                                    onClick = { viewModel.setTargetPageCount(2) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    modifier = Modifier.testTag("page_count_2_button")
                                ) {
                                    Text("2 Pages (Detailed)")
                                }
                            }
                            Text(
                                text = if (uiState.targetPageCount >= 2) {
                                    "Expands role bullets, projects, and skill groups to maximize JD keyword coverage across 2 pages."
                                } else {
                                    "Tightens bullets and top keywords to fit cleanly on 1 high-impact page."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // URL Fetch Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = uiState.jobUrlInput,
                            onValueChange = viewModel::updateJobUrl,
                            label = { Text("Job Posting URL (optional)") },
                            placeholder = { Text("https://boards.greenhouse.io/...") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("job_url_input")
                        )

                        OutlinedButton(
                            onClick = viewModel::fetchUrlIntoJd,
                            enabled = uiState.stage == TailorPipelineStage.Idle,
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("fetch_jd_url_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            if (uiState.stage == TailorPipelineStage.FetchingUrl) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Fetch")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.companyHint,
                            onValueChange = viewModel::updateCompanyHint,
                            label = { Text("Company (optional)") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = uiState.roleHint,
                            onValueChange = viewModel::updateRoleHint,
                            label = { Text("Role (optional)") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = uiState.jdTextInput,
                        onValueChange = viewModel::updateJdText,
                        label = { Text("Job Description Text") },
                        placeholder = { Text("Paste the full job description requirements and responsibilities here...") },
                        minLines = 7,
                        maxLines = 14,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("jd_text_input")
                    )

                    val isRunning = uiState.stage in listOf(
                        TailorPipelineStage.Tailoring,
                        TailorPipelineStage.Verifying,
                        TailorPipelineStage.Repairing,
                        TailorPipelineStage.CompilingPdf
                    )

                    if (isRunning) {
                        PipelineStepperCard(
                            stage = uiState.stage,
                            targetPages = uiState.targetPageCount
                        )
                    }

                    if (uiState.stage is TailorPipelineStage.Error) {
                        val err = (uiState.stage as TailorPipelineStage.Error).message
                        val needsKey = err.contains("App Check", ignoreCase = true) ||
                            err.contains("API key", ignoreCase = true)
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                if (needsKey) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Button(
                                            onClick = onGoToProfile,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("tailor_configure_api_key_button")
                                        ) {
                                            Text("Configure Gemini API Key")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { viewModel.runFullPipeline(context.applicationContext) },
                        enabled = !isRunning && uiState.stage != TailorPipelineStage.FetchingUrl,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("run_tailor_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Running Pipeline...")
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Tailor, Optimize & Build ${uiState.targetPageCount}-Page PDF")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PipelineStepperCard(
    stage: TailorPipelineStage,
    targetPages: Int
) {
    val stepIndex = when (stage) {
        TailorPipelineStage.Tailoring -> 0
        TailorPipelineStage.Verifying -> 1
        TailorPipelineStage.Repairing -> 1
        TailorPipelineStage.CompilingPdf -> 2
        else -> 0
    }
    val steps = listOf(
        "1. Optimizing resume with JD keywords & points",
        if (stage == TailorPipelineStage.Repairing) "2. Fixing timeline & structure..." else "2. Checking timeline & ATS structure",
        "3. Compiling ${targetPages}-Page ATS PDF"
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            steps.forEachIndexed { idx, label ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when {
                        idx < stepIndex -> Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Done",
                            tint = LocalSemanticColors.current.verified,
                            modifier = Modifier.size(20.dp)
                        )
                        idx == stepIndex -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        else -> Icon(
                            imageVector = Icons.Default.RadioButtonUnchecked,
                            contentDescription = "Pending",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (idx <= stepIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
