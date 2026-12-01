package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AtsProvider
import com.example.model.CuratedBoards
import com.example.model.DiscoveredJob
import com.example.model.TargetCompany
import com.example.model.UiState
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.DiscoverViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    onTailorJob: (DiscoveredJob) -> Unit,
    onOpenQuickTailor: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val companiesState by viewModel.companiesState.collectAsStateWithLifecycle()
    val feedState by viewModel.feedState.collectAsStateWithLifecycle()
    val masterProfile by viewModel.masterProfile.collectAsStateWithLifecycle()
    var showManageBoards by remember { mutableStateOf(false) }

    val companies = (companiesState as? UiState.Success)?.data.orEmpty()
    val filteredJobs = remember(feedState.jobs, feedState.searchQuery, feedState.selectedCompanyFilter) {
        val q = feedState.searchQuery.trim().lowercase()
        feedState.jobs.filter { job ->
            val matchesCompany = feedState.selectedCompanyFilter == null ||
                job.companyName.equals(feedState.selectedCompanyFilter, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                job.title.lowercase().contains(q) ||
                job.companyName.lowercase().contains(q) ||
                job.location.lowercase().contains(q) ||
                job.department.lowercase().contains(q)
            matchesCompany && matchesQuery
        }.sortedByDescending { it.fitScore ?: -1 }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Job Discovery",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Live Greenhouse, Lever & Ashby ATS boards",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = { viewModel.refreshBoards() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("refresh_boards_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh job boards"
                                )
                            }
                            IconButton(
                                onClick = { showManageBoards = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("manage_boards_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Manage company boards"
                                )
                            }
                        }
                    }

                    // Quick Tailor Banner
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenQuickTailor)
                            .testTag("quick_tailor_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Link,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Have a specific Job URL or JD?",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "Paste a posting link or text to tailor & audit immediately",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Text(
                                text = "Open",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }

                    if (masterProfile?.isSubstantial != true) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = LocalSemanticColors.current.warningContainer
                            ),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Complete your Master Profile to enable Fit Scoring & Tailoring.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onOpenProfile) {
                                    Text("Setup")
                                }
                            }
                        }
                    }

                    // Search & Score Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = feedState.searchQuery,
                            onValueChange = viewModel::updateSearchQuery,
                            placeholder = { Text("Search roles, locations, teams...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (feedState.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("discover_search_input")
                        )

                        OutlinedButton(
                            onClick = { viewModel.scoreVisibleTopJobs() },
                            enabled = filteredJobs.isNotEmpty(),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("score_top_jobs_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Score Top 5")
                        }
                    }

                    // Company Filter Chips
                    if (companies.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = feedState.selectedCompanyFilter == null,
                                onClick = { viewModel.selectCompanyFilter(null) },
                                label = { Text("All (${feedState.jobs.size})") }
                            )
                            companies.filter { it.enabled }.forEach { comp ->
                                FilterChip(
                                    selected = feedState.selectedCompanyFilter == comp.companyName,
                                    onClick = { viewModel.selectCompanyFilter(comp.companyName) },
                                    label = { Text(comp.companyName) }
                                )
                            }
                            FilterChip(
                                selected = false,
                                onClick = { showManageBoards = true },
                                label = { Text("+ Boards") }
                            )
                        }
                    }
                }
            }

            if (feedState.isRefreshing) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Fetching live postings from tracked ATS boards...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!feedState.statusMessage.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = feedState.statusMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = viewModel::clearStatusMessage) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss")
                            }
                        }
                    }
                }
            }

            if (feedState.boardErrors.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Some boards could not be reached:",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            feedState.boardErrors.forEach { err ->
                                Text(
                                    text = "• $err",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            if (!feedState.isRefreshing && filteredJobs.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_state),
                                contentDescription = "No job listings match",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(150.dp)
                                    .clip(MaterialTheme.shapes.medium),
                                contentScale = ContentScale.Crop
                            )
                            Text(
                                text = if (companies.none { it.enabled }) "No ATS Boards Enabled" else "No Matching Roles Found",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Enable company boards or add a custom Greenhouse, Lever, or Ashby slug to pull live roles.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = { showManageBoards = true }) {
                                Text("Configure Target Companies")
                            }
                        }
                    }
                }
            } else {
                items(filteredJobs, key = { it.externalId }) { job ->
                    DiscoveredJobCard(
                        job = job,
                        onScore = { viewModel.scoreSingleJob(job) },
                        onTailor = { onTailorJob(job) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showManageBoards) {
        ManageBoardsBottomSheet(
            companies = companies,
            onToggle = viewModel::toggleCompany,
            onDelete = viewModel::deleteCompany,
            onAdd = viewModel::addCompany,
            onDismiss = { showManageBoards = false }
        )
    }
}

@Composable
private fun DiscoveredJobCard(
    job: DiscoveredJob,
    onScore: () -> Unit,
    onTailor: () -> Unit
) {
    val semantic = LocalSemanticColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = "${job.companyName} • ${job.provider.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (job.department.isNotBlank()) {
                        Text(
                            text = job.department,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (job.fitScore != null) {
                    val containerColor = when {
                        job.fitScore >= 75 -> semantic.verifiedContainer
                        job.fitScore >= 55 -> semantic.warningContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val contentColor = when {
                        job.fitScore >= 75 -> semantic.verified
                        job.fitScore >= 55 -> semantic.warning
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(color = containerColor, shape = MaterialTheme.shapes.small) {
                        Text(
                            text = "${job.fitScore}% FIT",
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text(
                text = job.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = job.location,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!job.fitSummary.isNullOrBlank()) {
                Text(
                    text = job.fitSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onScore,
                    enabled = !job.isScoring,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("score_job_${job.externalId}"),
                    shape = MaterialTheme.shapes.medium
                ) {
                    if (job.isScoring) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scoring...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (job.fitScore == null) "Score Fit" else "Re-Score")
                    }
                }

                Button(
                    onClick = onTailor,
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp)
                        .testTag("tailor_job_${job.externalId}"),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text("Tailor Resume")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageBoardsBottomSheet(
    companies: List<TargetCompany>,
    onToggle: (TargetCompany) -> Unit,
    onDelete: (String) -> Unit,
    onAdd: (String, String, AtsProvider) -> Unit,
    onDismiss: () -> Unit
) {
    var companyName by remember { mutableStateOf("") }
    var boardSlug by remember { mutableStateOf("") }
    var selectedProvider by remember { mutableStateOf(AtsProvider.GREENHOUSE) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                Text(
                    text = "Tracked ATS Company Boards",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Connect public Greenhouse, Lever, or Ashby job boards.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Add Custom Board",
                            style = MaterialTheme.typography.titleSmall
                        )
                        OutlinedTextField(
                            value = companyName,
                            onValueChange = { companyName = it },
                            label = { Text("Company Name (e.g., Airbnb)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = boardSlug,
                            onValueChange = { boardSlug = it },
                            label = { Text("Board Slug (from ATS URL)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AtsProvider.entries.forEachIndexed { idx, provider ->
                                SegmentedButton(
                                    selected = selectedProvider == provider,
                                    onClick = { selectedProvider = provider },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = AtsProvider.entries.size
                                    )
                                ) {
                                    Text(provider.label)
                                }
                            }
                        }
                        Button(
                            onClick = {
                                if (companyName.isNotBlank() && boardSlug.isNotBlank()) {
                                    onAdd(companyName, boardSlug, selectedProvider)
                                    companyName = ""
                                    boardSlug = ""
                                }
                            },
                            enabled = companyName.isNotBlank() && boardSlug.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("add_custom_board_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Board")
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Quick Add Popular Boards",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CuratedBoards.presets.forEach { preset ->
                        val alreadyTracked = companies.any {
                            it.boardSlug.equals(preset.boardSlug, ignoreCase = true) &&
                                it.atsProvider == preset.provider
                        }
                        FilterChip(
                            selected = alreadyTracked,
                            onClick = {
                                if (!alreadyTracked) {
                                    onAdd(preset.companyName, preset.boardSlug, preset.provider)
                                }
                            },
                            label = { Text("${preset.companyName} (${preset.provider.label})") }
                        )
                    }
                }
            }

            item { HorizontalDivider() }

            items(companies, key = { it.id }) { company ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Business,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(company.companyName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${company.atsProvider.label} • /${company.boardSlug}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = company.enabled,
                            onCheckedChange = { onToggle(company) }
                        )
                        IconButton(
                            onClick = { onDelete(company.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Remove ${company.companyName}"
                            )
                        }
                    }
                }
            }
        }
    }
}
