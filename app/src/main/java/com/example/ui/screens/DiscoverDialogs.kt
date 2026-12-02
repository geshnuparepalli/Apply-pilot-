package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AtsProvider
import com.example.model.CuratedBoards
import com.example.model.TargetCompany
import com.example.model.TargetCountry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryPickerBottomSheet(
    selectedCountry: TargetCountry,
    onSelectCountry: (TargetCountry) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val countries = remember(search) {
        val q = search.trim().lowercase()
        TargetCountry.entries.filter {
            q.isEmpty() || it.label.lowercase().contains(q) || it.code.lowercase().contains(q)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Target Country",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Filter ATS, Remote, Naukri, LinkedIn & Indeed boards in your chosen country.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search countries...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear country search")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("country_search_input")
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(countries, key = { it.code }) { country ->
                    val isSelected = country == selectedCountry
                    Surface(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectCountry(country)
                                onDismiss()
                            }
                            .testTag("country_option_${country.code.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = country.code,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = country.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddTargetRoleDialog(
    existingRoles: List<String>,
    onAddRole: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var roleText by remember { mutableStateOf("") }
    val suggestions = remember(existingRoles) {
        listOf(
            "Android Engineer",
            "Software Engineer",
            "Backend Engineer",
            "Frontend Engineer",
            "Full Stack Engineer",
            "Mobile Developer",
            "Product Manager",
            "Data Analyst"
        ).filterNot { s -> existingRoles.any { it.equals(s, ignoreCase = true) } }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Target Role") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Only jobs matching your target roles will be kept and scraped from LinkedIn, Indeed, Naukri, Remote, and company boards.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = roleText,
                    onValueChange = { roleText = it },
                    label = { Text("Role title (e.g., Android Engineer)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_target_role_input")
                )
                if (suggestions.isNotEmpty()) {
                    Text(
                        text = "Quick suggestions",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        suggestions.take(6).forEach { suggestion ->
                            AssistChip(
                                onClick = {
                                    onAddRole(suggestion)
                                    onDismiss()
                                },
                                label = { Text(suggestion) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (roleText.isNotBlank()) {
                        onAddRole(roleText.trim())
                        onDismiss()
                    }
                },
                enabled = roleText.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_role_button")
            ) {
                Text("Add Role")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageBoardsBottomSheet(
    companies: List<TargetCompany>,
    onToggle: (TargetCompany) -> Unit,
    onDelete: (String) -> Unit,
    onAdd: (String, String, AtsProvider) -> Unit,
    onDismiss: () -> Unit
) {
    var companyName by remember { mutableStateOf("") }
    var boardSlug by remember { mutableStateOf("") }
    var selectedProvider by remember { mutableStateOf(AtsProvider.GREENHOUSE) }
    val boardProviders = remember { AtsProvider.entries.filter { it.isCompanyBoard } }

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
                            boardProviders.forEachIndexed { idx, provider ->
                                SegmentedButton(
                                    selected = selectedProvider == provider,
                                    onClick = { selectedProvider = provider },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = boardProviders.size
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
