package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ResumeFileExtractor
import com.example.model.EducationItem
import com.example.model.FaqItem
import com.example.model.MasterProfile
import com.example.model.ProjectItem
import com.example.model.SkillGroup
import com.example.model.ThemeStyle
import com.example.model.UiState
import com.example.model.WorkExperience
import com.example.ui.viewmodel.ProfileViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    currentTheme: ThemeStyle,
    onThemeSelected: (ThemeStyle) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()
    val aiKeyState by viewModel.aiKeyState.collectAsStateWithLifecycle()

    var showImportDialog by remember { mutableStateOf(false) }
    var showContactDialog by remember { mutableStateOf(false) }
    var showGeminiKeyDialog by remember { mutableStateOf(false) }
    var editingExp by remember { mutableStateOf<WorkExperience?>(null) }
    var editingSkill by remember { mutableStateOf<SkillGroup?>(null) }
    var editingProject by remember { mutableStateOf<ProjectItem?>(null) }
    var editingEdu by remember { mutableStateOf<EducationItem?>(null) }
    var editingFaq by remember { mutableStateOf<FaqItem?>(null) }

    val resumeFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showImportDialog = false
            viewModel.importResumeFromUri(context, uri)
        }
    }

    val authUser = Firebase.auth.currentUser
    val profile = (profileState as? UiState.Success)?.data ?: MasterProfile(
        userId = authUser?.uid.orEmpty(),
        fullName = authUser?.displayName.orEmpty(),
        email = authUser?.email.orEmpty()
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (profileState is UiState.Loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Master Knowledge Base", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "Verified source of truth for tailoring & FAQ autofill",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sign Out")
                        }
                    }
                }

                if (!actionState.message.isNullOrBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(actionState.message!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                IconButton(onClick = viewModel::clearMessage) {
                                    Icon(Icons.Default.Close, contentDescription = "Dismiss")
                                }
                            }
                        }
                    }
                }

                // Quick Import & Starter Profile Actions
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (profile.isSubstantial) "Update via Resume File or Text" else "Quick Onboarding",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Upload your resume (PDF, Word .docx/.doc, Google Docs, RTF, ODT, or TXT) for automatic Gemini extraction, or paste text / load a starter template.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            Button(
                                onClick = {
                                    resumeFileLauncher.launch(ResumeFileExtractor.SUPPORTED_MIME_TYPES)
                                },
                                enabled = !actionState.isParsingResume && !actionState.isSaving,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("upload_resume_file_button")
                            ) {
                                if (actionState.isParsingResume) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Importing Resume...")
                                } else {
                                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Upload PDF, Word, or Docs")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showImportDialog = true },
                                    enabled = !actionState.isParsingResume,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("import_resume_button")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Paste Text")
                                }
                                OutlinedButton(
                                    onClick = viewModel::loadStarterProfile,
                                    enabled = !actionState.isSaving && !actionState.isParsingResume,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("load_sample_profile_button")
                                ) {
                                    Text("Load Starter")
                                }
                            }
                        }
                    }
                }

                // Gemini AI Engine & Connection Card
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = MaterialTheme.shapes.large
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Gemini AI Engine", style = MaterialTheme.typography.titleSmall)
                                }
                                Surface(
                                    color = if (aiKeyState.hasPersonalKey || aiKeyState.hasBuildSecretKey) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = aiKeyState.activeMode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (aiKeyState.hasPersonalKey || aiKeyState.hasBuildSecretKey) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (aiKeyState.hasPersonalKey) {
                                    "Saved device key: ${aiKeyState.maskedPersonalKey}"
                                } else {
                                    aiKeyState.activeMode.subtitle
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.clearAiTestStatus()
                                        showGeminiKeyDialog = true
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("configure_gemini_key_button")
                                ) {
                                    Text(if (aiKeyState.hasPersonalKey) "Update Key" else "Add Gemini API Key")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.testGeminiConnection() },
                                    enabled = !actionState.isTestingAiKey,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("quick_test_gemini_button")
                                ) {
                                    if (actionState.isTestingAiKey) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text("Test")
                                    }
                                }
                            }
                        }
                    }
                }

                // Visual Theme Switcher
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Studio Theme", style = MaterialTheme.typography.titleSmall)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ThemeStyle.entries.forEach { style ->
                                    FilterChip(
                                        selected = currentTheme == style,
                                        onClick = { onThemeSelected(style) },
                                        label = { Text(style.label) },
                                        modifier = Modifier.testTag("theme_chip_${style.name.lowercase()}")
                                    )
                                }
                            }
                            Text(
                                text = currentTheme.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Contact & Summary
                item {
                    SectionCard(
                        title = "Personal & Base Summary",
                        actionIcon = Icons.Default.Edit,
                        actionDescription = "Edit contact and summary",
                        onAction = { showContactDialog = true }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(
                                    profile.fullName.ifBlank { "Add your name" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    listOf(profile.email, profile.location, profile.phone).filter { it.isNotBlank() }.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (profile.baseSummary.isNotBlank()) {
                            Text(profile.baseSummary, style = MaterialTheme.typography.bodySmall)
                        }
                        if (profile.targetRoles.isNotEmpty()) {
                            Text(
                                "Target Roles: ${profile.targetRoles.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Experience Bullet Pools
                item {
                    SectionCard(
                        title = "Experience Bullet Pool (${profile.experiences.size})",
                        actionIcon = Icons.Default.Add,
                        actionDescription = "Add experience",
                        onAction = { editingExp = WorkExperience() }
                    ) {
                        if (profile.experiences.isEmpty()) {
                            Text("No roles added yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            profile.experiences.forEachIndexed { idx, exp ->
                                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${exp.role} — ${exp.company}", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${exp.location} | ${exp.startDate} – ${exp.endDate} • ${exp.bullets.size} bullets",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        IconButton(onClick = { editingExp = exp }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit ${exp.company}")
                                        }
                                        IconButton(onClick = { viewModel.deleteExperience(exp.id) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${exp.company}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Technical Skill Groups
                item {
                    SectionCard(
                        title = "Verified Skill Groups (${profile.skillGroups.size})",
                        actionIcon = Icons.Default.Add,
                        actionDescription = "Add skill group",
                        onAction = { editingSkill = SkillGroup() }
                    ) {
                        if (profile.skillGroups.isEmpty()) {
                            Text("No skills added yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            profile.skillGroups.forEach { sg ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sg.category, style = MaterialTheme.typography.labelLarge)
                                        Text(sg.items.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Row {
                                        IconButton(onClick = { editingSkill = sg }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit ${sg.category}")
                                        }
                                        IconButton(onClick = { viewModel.deleteSkillGroup(sg.category) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${sg.category}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Projects
                item {
                    SectionCard(
                        title = "Projects (${profile.projects.size})",
                        actionIcon = Icons.Default.Add,
                        actionDescription = "Add project",
                        onAction = { editingProject = ProjectItem() }
                    ) {
                        if (profile.projects.isEmpty()) {
                            Text("No projects added yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            profile.projects.forEach { proj ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(proj.name, style = MaterialTheme.typography.titleSmall)
                                        Text(proj.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Row {
                                        IconButton(onClick = { editingProject = proj }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit ${proj.name}")
                                        }
                                        IconButton(onClick = { viewModel.deleteProject(proj.id) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${proj.name}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Education
                item {
                    SectionCard(
                        title = "Education (${profile.education.size})",
                        actionIcon = Icons.Default.Add,
                        actionDescription = "Add education",
                        onAction = { editingEdu = EducationItem() }
                    ) {
                        if (profile.education.isEmpty()) {
                            Text("No education added yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            profile.education.forEach { edu ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(edu.degree, style = MaterialTheme.typography.titleSmall)
                                        Text("${edu.institution} • ${edu.dates}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Row {
                                        IconButton(onClick = { editingEdu = edu }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit ${edu.institution}")
                                        }
                                        IconButton(onClick = { viewModel.deleteEducation(edu.id) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${edu.institution}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // FAQ Bank for HITL Application Copilot
                item {
                    SectionCard(
                        title = "Application FAQ Bank (${profile.faqs.size})",
                        actionIcon = Icons.Default.Add,
                        actionDescription = "Add FAQ",
                        onAction = { editingFaq = FaqItem() }
                    ) {
                        if (profile.faqs.isEmpty()) {
                            Text("Save answers for Work Auth, Notice Period, and Salary for 1-tap copy while applying.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            profile.faqs.forEach { faq ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.extraSmall) {
                                            Text(faq.question, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }
                                        Text(faq.answer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                                    }
                                    Row {
                                        IconButton(onClick = { editingFaq = faq }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit FAQ")
                                        }
                                        IconButton(onClick = { viewModel.deleteFaq(faq.id) }) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete FAQ")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }

    if (showGeminiKeyDialog) {
        ConfigureGeminiKeyDialog(
            hasPersonalKey = aiKeyState.hasPersonalKey,
            isTesting = actionState.isTestingAiKey,
            testStatus = actionState.aiKeyTestStatus,
            onTestKey = { candidate -> viewModel.testGeminiConnection(candidate) },
            onSaveKey = viewModel::saveCustomGeminiApiKey,
            onClearKey = viewModel::clearCustomGeminiApiKey,
            onDismiss = {
                viewModel.clearAiTestStatus()
                showGeminiKeyDialog = false
            }
        )
    }

    if (showImportDialog) {
        ImportResumeDialog(
            isParsing = actionState.isParsingResume,
            onDismiss = { showImportDialog = false },
            onPickFile = { resumeFileLauncher.launch(ResumeFileExtractor.SUPPORTED_MIME_TYPES) },
            onImport = { text -> viewModel.parseAndImportResume(text) { showImportDialog = false } }
        )
    }

    if (showContactDialog) {
        EditContactSummaryDialog(
            profile = profile,
            onDismiss = { showContactDialog = false },
            onSave = { name, email, phone, loc, li, gh, pf, sum, roles ->
                viewModel.updateContactAndSummary(name, email, phone, loc, li, gh, pf, sum, roles)
                showContactDialog = false
            }
        )
    }

    editingExp?.let { exp ->
        EditExperienceDialog(
            initial = exp,
            onDismiss = { editingExp = null },
            onSave = {
                viewModel.upsertExperience(it)
                editingExp = null
            }
        )
    }

    editingSkill?.let { sg ->
        EditSkillGroupDialog(
            initial = sg,
            onDismiss = { editingSkill = null },
            onSave = { cat, csv, replace ->
                viewModel.upsertSkillGroup(cat, csv, replace)
                editingSkill = null
            }
        )
    }

    editingProject?.let { proj ->
        EditProjectDialog(
            initial = proj,
            onDismiss = { editingProject = null },
            onSave = {
                viewModel.upsertProject(it)
                editingProject = null
            }
        )
    }

    editingEdu?.let { edu ->
        EditEducationDialog(
            initial = edu,
            onDismiss = { editingEdu = null },
            onSave = {
                viewModel.upsertEducation(it)
                editingEdu = null
            }
        )
    }

    editingFaq?.let { faq ->
        EditFaqDialog(
            initial = faq,
            onDismiss = { editingFaq = null },
            onSave = {
                viewModel.upsertFaq(it)
                editingFaq = null
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    actionDescription: String,
    onAction: () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large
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
                Text(title, style = MaterialTheme.typography.titleMedium)
                IconButton(
                    onClick = onAction,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(actionIcon, contentDescription = actionDescription)
                }
            }
            content()
        }
    }
}
