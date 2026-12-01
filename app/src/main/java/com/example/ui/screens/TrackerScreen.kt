package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.ApplicationStatus
import com.example.model.JobApplication
import com.example.model.UiState
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.TrackerViewModel
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackerScreen(
    viewModel: TrackerViewModel,
    onOpenApplicationInStudio: (JobApplication) -> Unit,
    onGoToTailor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appsState by viewModel.applicationsState.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    var selectedApp by remember { mutableStateOf<JobApplication?>(null) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when (val state = appsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text(
                            text = state.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
            is UiState.Success -> {
                val allApps = state.data
                val filteredApps = remember(allApps, filterState.selectedStatus, filterState.searchQuery) {
                    val q = filterState.searchQuery.trim().lowercase()
                    allApps.filter { app ->
                        val statusMatch = filterState.selectedStatus == null ||
                            app.applicationStatus == filterState.selectedStatus
                        val queryMatch = q.isEmpty() ||
                            app.companyName.lowercase().contains(q) ||
                            app.roleTitle.lowercase().contains(q)
                        statusMatch && queryMatch
                    }
                }

                val appliedCount = allApps.count {
                    it.applicationStatus in listOf(
                        ApplicationStatus.APPLIED,
                        ApplicationStatus.INTERVIEW,
                        ApplicationStatus.OFFER
                    )
                }
                val interviewCount = allApps.count {
                    it.applicationStatus in listOf(ApplicationStatus.INTERVIEW, ApplicationStatus.OFFER)
                }
                val avgFit = if (allApps.isNotEmpty()) {
                    allApps.map { it.fitScoreInt }.average().toInt()
                } else 0

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Application Tracker",
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Text(
                                text = "Archived resume versions, audit status & interview pipeline",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            // Metrics Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricTile("Total", allApps.size.toString(), Modifier.weight(1f))
                                MetricTile("Applied", appliedCount.toString(), Modifier.weight(1f))
                                MetricTile("Interviews", interviewCount.toString(), Modifier.weight(1f))
                                MetricTile("Avg Fit", "$avgFit%", Modifier.weight(1f))
                            }

                            OutlinedTextField(
                                value = filterState.searchQuery,
                                onValueChange = viewModel::updateSearchQuery,
                                placeholder = { Text("Filter by company or role...") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (filterState.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tracker_search_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = filterState.selectedStatus == null,
                                    onClick = { viewModel.selectStatusFilter(null) },
                                    label = { Text("All (${allApps.size})") }
                                )
                                ApplicationStatus.entries.forEach { st ->
                                    val count = allApps.count { it.applicationStatus == st }
                                    FilterChip(
                                        selected = filterState.selectedStatus == st,
                                        onClick = { viewModel.selectStatusFilter(st) },
                                        label = { Text("${st.label} ($count)") }
                                    )
                                }
                            }
                        }
                    }

                    if (!filterState.feedbackMessage.isNullOrBlank()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(filterState.feedbackMessage!!, style = MaterialTheme.typography.bodySmall)
                                    IconButton(onClick = viewModel::clearFeedback) {
                                        Icon(Icons.Default.Close, contentDescription = "Dismiss")
                                    }
                                }
                            }
                        }
                    }

                    if (filteredApps.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = MaterialTheme.shapes.large
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_state),
                                        contentDescription = "Empty application tracker",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(150.dp)
                                            .clip(MaterialTheme.shapes.medium),
                                        contentScale = ContentScale.Crop
                                    )
                                    Text(
                                        text = "No Applications Logged Yet",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Tailor a resume from Discover or paste a Job Description in Tailor Studio to archive your first version.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(onClick = onGoToTailor) {
                                        Text("Open Tailor Studio")
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredApps, key = { it.id }) { app ->
                            ApplicationTrackerCard(
                                app = app,
                                onClick = { selectedApp = app }
                            )
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }

    selectedApp?.let { app ->
        ApplicationDetailSheet(
            app = app,
            onDismiss = { selectedApp = null },
            onSaveStatus = { status, notes ->
                viewModel.updateStatusAndNotes(app.id, status, notes)
                selectedApp = null
            },
            onOpenInStudio = {
                selectedApp = null
                onOpenApplicationInStudio(app)
            },
            onDelete = {
                viewModel.deleteApplication(app.id)
                selectedApp = null
            }
        )
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ApplicationTrackerCard(
    app: JobApplication,
    onClick: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    val dateFormat = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }
    val dateLabel = (app.appliedAt ?: app.updatedAt ?: app.createdAt)?.toDate()?.let { dateFormat.format(it) } ?: "Today"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("tracker_card_${app.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text(
                        text = app.applicationStatus.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (app.verificationPassed) Icons.Default.Verified else Icons.Default.WarningAmber,
                        contentDescription = if (app.verificationPassed) "Verified" else "Needs review",
                        tint = if (app.verificationPassed) semantic.verified else semantic.warning,
                        modifier = Modifier.size(16.dp)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = "${app.fitScoreInt}% FIT",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Text(
                text = app.roleTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = app.companyName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (app.notes.isNotBlank()) {
                Text(
                    text = app.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApplicationDetailSheet(
    app: JobApplication,
    onDismiss: () -> Unit,
    onSaveStatus: (ApplicationStatus, String) -> Unit,
    onOpenInStudio: () -> Unit,
    onDelete: () -> Unit
) {
    var selectedStatus by remember(app.id) { mutableStateOf(app.applicationStatus) }
    var notes by remember(app.id) { mutableStateOf(app.notes) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = app.roleTitle, style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "${app.companyName} • ${app.fitScoreInt}% Fit Score",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Text(text = "Pipeline Status", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ApplicationStatus.entries.forEach { st ->
                    FilterChip(
                        selected = selectedStatus == st,
                        onClick = { selectedStatus = st },
                        label = { Text(st.label) }
                    )
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Interview / Application Notes") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenInStudio,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_in_studio_button")
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Resume & PDF")
                }

                Button(
                    onClick = { onSaveStatus(selectedStatus, notes) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("save_tracker_status_button")
                ) {
                    Text("Save Status")
                }
            }

            TextButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.End)
                    .minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Delete Record", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
