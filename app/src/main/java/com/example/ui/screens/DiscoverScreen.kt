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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AtsProvider
import com.example.model.DiscoveredJob
import com.example.model.TargetCountry
import com.example.model.UiState
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.viewmodel.DiscoverFeedState
import com.example.ui.viewmodel.DiscoverViewModel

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
    var showCountryPicker by remember { mutableStateOf(false) }
    var showAddRoleDialog by remember { mutableStateOf(false) }

    val companies = (companiesState as? UiState.Success)?.data.orEmpty()
    val filteredJobs = remember(
        feedState.jobs,
        feedState.searchQuery,
        feedState.selectedCompanyFilter,
        feedState.selectedSourceFilter
    ) {
        val q = feedState.searchQuery.trim().lowercase()
        feedState.jobs.filter { job ->
            val matchesSource = feedState.selectedSourceFilter == null ||
                job.provider == feedState.selectedSourceFilter
            val matchesCompany = feedState.selectedCompanyFilter == null ||
                job.companyName.equals(feedState.selectedCompanyFilter, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                job.title.lowercase().contains(q) ||
                job.companyName.lowercase().contains(q) ||
                job.location.lowercase().contains(q) ||
                job.department.lowercase().contains(q)
            matchesSource && matchesCompany && matchesQuery
        }.sortedByDescending { it.fitScore ?: -1 }
    }

    val linkedInCount = remember(feedState.jobs) { feedState.jobs.count { it.provider == AtsProvider.LINKEDIN } }
    val indeedCount = remember(feedState.jobs) { feedState.jobs.count { it.provider == AtsProvider.INDEED } }
    val naukriCount = remember(feedState.jobs) { feedState.jobs.count { it.provider == AtsProvider.NAUKRI } }
    val remotiveCount = remember(feedState.jobs) { feedState.jobs.count { it.provider == AtsProvider.REMOTIVE } }
    val arbeitnowCount = remember(feedState.jobs) { feedState.jobs.count { it.provider == AtsProvider.ARBEITNOW } }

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
                                text = if (feedState.selectedCountry == TargetCountry.WORLDWIDE) {
                                    "LinkedIn, Indeed, Naukri, Remote & ATS boards"
                                } else {
                                    "LinkedIn, Indeed, Naukri, Remote & ATS • ${feedState.selectedCountry.label}"
                                },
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
                    QuickTailorBanner(onClick = onOpenQuickTailor)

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

                    // Target Country, Sources & Target Roles Controls
                    TargetingControlCard(
                        feedState = feedState,
                        onOpenCountryPicker = { showCountryPicker = true },
                        onToggleRemote = { viewModel.toggleIncludeRemote(!feedState.includeRemote) },
                        onToggleLinkedIn = viewModel::toggleSourceLinkedIn,
                        onToggleIndeed = viewModel::toggleSourceIndeed,
                        onToggleNaukri = viewModel::toggleSourceNaukri,
                        onToggleRemoteBoards = viewModel::toggleSourceRemoteBoards,
                        onToggleAts = viewModel::toggleSourceAtsBoards,
                        onToggleOnlyTargetRoles = { viewModel.toggleOnlyTargetRoles(!feedState.onlyTargetRoles) },
                        onAddRoleClick = { showAddRoleDialog = true },
                        onRemoveRole = viewModel::removeTargetRole
                    )

                    // Search & Score Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = feedState.searchQuery,
                            onValueChange = viewModel::updateSearchQuery,
                            placeholder = { Text("Filter results by title, city...") },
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

                    // Result Source & Company Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = feedState.selectedSourceFilter == null && feedState.selectedCompanyFilter == null,
                            onClick = {
                                viewModel.selectSourceFilter(null)
                                viewModel.selectCompanyFilter(null)
                            },
                            label = { Text("All (${feedState.jobs.size})") }
                        )
                        if (feedState.enableLinkedIn) {
                            FilterChip(
                                selected = feedState.selectedSourceFilter == AtsProvider.LINKEDIN,
                                onClick = { viewModel.selectSourceFilter(AtsProvider.LINKEDIN) },
                                label = { Text("LinkedIn ($linkedInCount)") }
                            )
                        }
                        if (feedState.enableIndeed) {
                            FilterChip(
                                selected = feedState.selectedSourceFilter == AtsProvider.INDEED,
                                onClick = { viewModel.selectSourceFilter(AtsProvider.INDEED) },
                                label = { Text("Indeed ($indeedCount)") }
                            )
                        }
                        if (feedState.enableNaukri) {
                            FilterChip(
                                selected = feedState.selectedSourceFilter == AtsProvider.NAUKRI,
                                onClick = { viewModel.selectSourceFilter(AtsProvider.NAUKRI) },
                                label = { Text("Naukri ($naukriCount)") }
                            )
                        }
                        if (feedState.enableRemoteBoards) {
                            FilterChip(
                                selected = feedState.selectedSourceFilter == AtsProvider.REMOTIVE,
                                onClick = { viewModel.selectSourceFilter(AtsProvider.REMOTIVE) },
                                label = { Text("Remotive ($remotiveCount)") }
                            )
                            FilterChip(
                                selected = feedState.selectedSourceFilter == AtsProvider.ARBEITNOW,
                                onClick = { viewModel.selectSourceFilter(AtsProvider.ARBEITNOW) },
                                label = { Text("Arbeitnow ($arbeitnowCount)") }
                            )
                        }
                        if (feedState.enableAtsBoards) {
                            companies.filter { it.enabled }.forEach { comp ->
                                FilterChip(
                                    selected = feedState.selectedCompanyFilter == comp.companyName,
                                    onClick = { viewModel.selectCompanyFilter(comp.companyName) },
                                    label = { Text(comp.companyName) }
                                )
                            }
                        }
                        FilterChip(
                            selected = false,
                            onClick = { showManageBoards = true },
                            label = { Text("+ Boards") }
                        )
                    }
                }
            }

            if (feedState.isRefreshing) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Scraping matching roles from enabled sources...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (feedState.rawScannedCount > 0) {
                item {
                    Text(
                        text = if (feedState.onlyTargetRoles && feedState.targetRoles.isNotEmpty()) {
                            "Showing ${filteredJobs.size} target-role matches (filtered from ${feedState.rawScannedCount} scraped)"
                        } else {
                            "Showing ${filteredJobs.size} postings"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!feedState.statusMessage.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (feedState.needsApiKeySetup) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            }
                        ),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = feedState.statusMessage!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (feedState.needsApiKeySetup) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = viewModel::clearStatusMessage,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss",
                                        tint = if (feedState.needsApiKeySetup) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        }
                                    )
                                }
                            }
                            if (feedState.needsApiKeySetup) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Button(
                                        onClick = onOpenProfile,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("discover_add_api_key_button")
                                    ) {
                                        Text("Add Gemini API Key")
                                    }
                                }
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Some sources could not be reached:",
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
                            IconButton(onClick = viewModel::clearBoardErrors) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss source notices",
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            if (!feedState.isRefreshing && filteredJobs.isEmpty()) {
                item {
                    DiscoverEmptyStateCard(
                        feedState = feedState,
                        hasEnabledBoards = companies.any { it.enabled },
                        onAddRole = { showAddRoleDialog = true },
                        onOpenCountryPicker = { showCountryPicker = true },
                        onManageBoards = { showManageBoards = true }
                    )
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

    if (showCountryPicker) {
        CountryPickerBottomSheet(
            selectedCountry = feedState.selectedCountry,
            onSelectCountry = viewModel::selectCountry,
            onDismiss = { showCountryPicker = false }
        )
    }

    if (showAddRoleDialog) {
        AddTargetRoleDialog(
            existingRoles = feedState.targetRoles,
            onAddRole = viewModel::addTargetRole,
            onDismiss = { showAddRoleDialog = false }
        )
    }
}

@Composable
private fun QuickTailorBanner(onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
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
                        text = "Paste a LinkedIn, Indeed, Naukri, or ATS link to tailor immediately",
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
}

@Composable
private fun TargetingControlCard(
    feedState: DiscoverFeedState,
    onOpenCountryPicker: () -> Unit,
    onToggleRemote: () -> Unit,
    onToggleLinkedIn: () -> Unit,
    onToggleIndeed: () -> Unit,
    onToggleNaukri: () -> Unit,
    onToggleRemoteBoards: () -> Unit,
    onToggleAts: () -> Unit,
    onToggleOnlyTargetRoles: () -> Unit,
    onAddRoleClick: () -> Unit,
    onRemoveRole: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Country & Remote Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenCountryPicker,
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("country_selector_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Country: ${feedState.selectedCountry.label}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "Choose country"
                    )
                }

                FilterChip(
                    selected = feedState.includeRemote,
                    onClick = onToggleRemote,
                    leadingIcon = if (feedState.includeRemote) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    label = { Text("Remote") },
                    modifier = Modifier.testTag("include_remote_chip")
                )
            }

            // Job Sources & Target-Role Mode Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = feedState.enableLinkedIn,
                    onClick = onToggleLinkedIn,
                    leadingIcon = if (feedState.enableLinkedIn) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("LinkedIn") },
                    modifier = Modifier.testTag("source_linkedin_chip")
                )
                FilterChip(
                    selected = feedState.enableIndeed,
                    onClick = onToggleIndeed,
                    leadingIcon = if (feedState.enableIndeed) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("Indeed") },
                    modifier = Modifier.testTag("source_indeed_chip")
                )
                FilterChip(
                    selected = feedState.enableNaukri,
                    onClick = onToggleNaukri,
                    leadingIcon = if (feedState.enableNaukri) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("Naukri") },
                    modifier = Modifier.testTag("source_naukri_chip")
                )
                FilterChip(
                    selected = feedState.enableRemoteBoards,
                    onClick = onToggleRemoteBoards,
                    leadingIcon = if (feedState.enableRemoteBoards) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("Remote Boards") },
                    modifier = Modifier.testTag("source_remote_chip")
                )
                FilterChip(
                    selected = feedState.enableAtsBoards,
                    onClick = onToggleAts,
                    leadingIcon = if (feedState.enableAtsBoards) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("ATS Boards") },
                    modifier = Modifier.testTag("source_ats_chip")
                )
                FilterChip(
                    selected = feedState.onlyTargetRoles,
                    onClick = onToggleOnlyTargetRoles,
                    leadingIcon = if (feedState.onlyTargetRoles) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("Target Roles Only") },
                    modifier = Modifier.testTag("only_target_roles_chip")
                )
            }

            // Target Roles Chip Strip
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (feedState.onlyTargetRoles) {
                            "Target Roles (${feedState.targetRoles.size})"
                        } else {
                            "Target Roles (Filter Off)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    feedState.targetRoles.forEachIndexed { idx, role ->
                        InputChip(
                            selected = true,
                            onClick = { onRemoveRole(role) },
                            label = { Text(role) },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove $role",
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("target_role_chip_$idx")
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = onAddRoleClick,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Add Role") },
                        modifier = Modifier.testTag("add_target_role_chip")
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverEmptyStateCard(
    feedState: DiscoverFeedState,
    hasEnabledBoards: Boolean,
    onAddRole: () -> Unit,
    onOpenCountryPicker: () -> Unit,
    onManageBoards: () -> Unit
) {
    val needsTargetRole = feedState.onlyTargetRoles && feedState.targetRoles.isEmpty()
    val noSourceEnabled = !feedState.enableLinkedIn && !feedState.enableIndeed &&
        !feedState.enableNaukri && !feedState.enableRemoteBoards &&
        (!feedState.enableAtsBoards || !hasEnabledBoards)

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
                text = when {
                    needsTargetRole -> "Add Your Target Roles"
                    noSourceEnabled -> "No Job Sources Enabled"
                    else -> "No Matching Roles Found"
                },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = when {
                    needsTargetRole ->
                        "ApplyPilot hides random jobs and only scrapes openings matching your Target Roles. Add a role (or upload your resume in Profile) to start."
                    noSourceEnabled ->
                        "Enable LinkedIn, Indeed, Naukri, Remote Boards, or at least one ATS Company Board above to fetch live openings."
                    else ->
                        "No roles matched ${feedState.targetRoles.joinToString(", ")} in ${feedState.selectedCountry.label}. Try broadening your role titles or switching country."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (needsTargetRole) {
                    Button(
                        onClick = onAddRole,
                        modifier = Modifier.testTag("empty_add_role_button")
                    ) {
                        Text("Add Target Role")
                    }
                } else {
                    OutlinedButton(onClick = onOpenCountryPicker) {
                        Text("Change Country")
                    }
                    Button(onClick = onManageBoards) {
                        Text("Company Boards")
                    }
                }
            }
        }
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
                        color = when (job.provider) {
                            AtsProvider.LINKEDIN -> MaterialTheme.colorScheme.primaryContainer
                            AtsProvider.INDEED -> MaterialTheme.colorScheme.tertiaryContainer
                            AtsProvider.NAUKRI -> semantic.verifiedContainer
                            else -> MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = "${job.companyName} • ${job.provider.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = when (job.provider) {
                                AtsProvider.LINKEDIN -> MaterialTheme.colorScheme.onPrimaryContainer
                                AtsProvider.INDEED -> MaterialTheme.colorScheme.onTertiaryContainer
                                AtsProvider.NAUKRI -> semantic.verified
                                else -> MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (job.department.isNotBlank() && job.provider.isCompanyBoard) {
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
