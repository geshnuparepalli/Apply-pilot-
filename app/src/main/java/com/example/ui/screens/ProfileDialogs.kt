package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.EducationItem
import com.example.model.FaqItem
import com.example.model.MasterProfile
import com.example.model.ProjectItem
import com.example.model.SkillGroup
import com.example.model.WorkExperience

@Composable
fun ConfigureGeminiKeyDialog(
    hasPersonalKey: Boolean,
    isTesting: Boolean,
    testStatus: String?,
    onTestKey: (String?) -> Unit,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onDismiss: () -> Unit
) {
    var apiKeyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isTesting) onDismiss() },
        icon = { Icon(Icons.Default.Key, contentDescription = null) },
        title = { Text("Gemini API Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste a Gemini API key from Google AI Studio to run Fit Scoring, Resume Tailoring, and PDF Parsing directly on sideloaded Android phones. Stored only on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text(if (hasPersonalKey) "Replace saved key (AIza...)" else "Enter Gemini API key (AIza...)") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showKey) "Hide key" else "Show key"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_api_key_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onTestKey(apiKeyInput.trim().takeIf { it.isNotBlank() }) },
                        enabled = !isTesting && (apiKeyInput.isNotBlank() || hasPersonalKey),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("test_gemini_key_button")
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Testing...")
                        } else {
                            Text("Test Connection")
                        }
                    }
                    if (hasPersonalKey) {
                        TextButton(
                            onClick = {
                                onClearKey()
                                onDismiss()
                            },
                            enabled = !isTesting,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("clear_gemini_key_button")
                        ) {
                            Text("Remove")
                        }
                    }
                }

                if (!testStatus.isNullOrBlank()) {
                    Surface(
                        color = if (testStatus.startsWith("Failed", ignoreCase = true)) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = testStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (testStatus.startsWith("Failed", ignoreCase = true)) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveKey(apiKeyInput)
                    onDismiss()
                },
                enabled = !isTesting && apiKeyInput.trim().length >= 16,
                modifier = Modifier.testTag("save_gemini_key_button")
            ) {
                Text("Save Key")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isTesting) {
                Text("Close")
            }
        }
    )
}

@Composable
fun ImportResumeDialog(
    isParsing: Boolean,
    onDismiss: () -> Unit,
    onPickFile: () -> Unit,
    onImport: (String) -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!isParsing) onDismiss() },
        title = { Text("Import Your Resume") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Choose a PDF, Word (.docx/.doc), Google Doc, ODT, RTF, or TXT file—or paste your resume text below.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = onPickFile,
                    enabled = !isParsing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("dialog_pick_resume_file_button")
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose PDF / Word / Docs File")
                }
                HorizontalDivider()
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    minLines = 5,
                    maxLines = 10,
                    placeholder = { Text("Or paste resume text here...") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(rawText) },
                enabled = !isParsing && rawText.trim().length >= 40
            ) {
                if (isParsing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Parsing...")
                } else {
                    Text("Parse & Save")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isParsing) { Text("Cancel") }
        }
    )
}

@Composable
fun EditContactSummaryDialog(
    profile: MasterProfile,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, String, String) -> Unit
) {
    var fullName by remember { mutableStateOf(profile.fullName) }
    var email by remember { mutableStateOf(profile.email) }
    var phone by remember { mutableStateOf(profile.phone) }
    var location by remember { mutableStateOf(profile.location) }
    var linkedin by remember { mutableStateOf(profile.linkedinUrl) }
    var github by remember { mutableStateOf(profile.githubUrl) }
    var portfolio by remember { mutableStateOf(profile.portfolioUrl) }
    var summary by remember { mutableStateOf(profile.baseSummary) }
    var targetRoles by remember { mutableStateOf(profile.targetRoles.joinToString(", ")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Contact & Base Summary") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Location") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = linkedin, onValueChange = { linkedin = it }, label = { Text("LinkedIn URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = github, onValueChange = { github = it }, label = { Text("GitHub URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = portfolio, onValueChange = { portfolio = it }, label = { Text("Portfolio URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = targetRoles, onValueChange = { targetRoles = it }, label = { Text("Target Roles (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = summary, onValueChange = { summary = it }, label = { Text("Base Summary") }, minLines = 3, maxLines = 5, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(fullName, email, phone, location, linkedin, github, portfolio, summary, targetRoles)
                },
                enabled = fullName.isNotBlank() && email.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditExperienceDialog(
    initial: WorkExperience,
    onDismiss: () -> Unit,
    onSave: (WorkExperience) -> Unit
) {
    var company by remember { mutableStateOf(initial.company) }
    var role by remember { mutableStateOf(initial.role) }
    var location by remember { mutableStateOf(initial.location) }
    var startDate by remember { mutableStateOf(initial.startDate) }
    var endDate by remember { mutableStateOf(initial.endDate) }
    var bulletsText by remember { mutableStateOf(initial.bullets.joinToString("\n")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Add Work Experience" else "Edit Work Experience") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = role, onValueChange = { role = it }, label = { Text("Job Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Company") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Location") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = startDate, onValueChange = { startDate = it }, label = { Text("Start") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = endDate, onValueChange = { endDate = it }, label = { Text("End") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(
                    value = bulletsText,
                    onValueChange = { bulletsText = it },
                    label = { Text("Achievement Bullets (1 per line)") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bullets = bulletsText.lines().map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotEmpty() }
                    onSave(
                        initial.copy(
                            company = company.trim(),
                            role = role.trim(),
                            location = location.trim(),
                            startDate = startDate.trim(),
                            endDate = endDate.trim(),
                            bullets = bullets
                        )
                    )
                },
                enabled = company.isNotBlank() && role.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditSkillGroupDialog(
    initial: SkillGroup,
    onDismiss: () -> Unit,
    onSave: (category: String, itemsCsv: String, replaceCategory: String?) -> Unit
) {
    var category by remember { mutableStateOf(initial.category) }
    var itemsCsv by remember { mutableStateOf(initial.items.joinToString(", ")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.category.isBlank()) "Add Skill Group" else "Edit Skill Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category (e.g., Languages)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = itemsCsv, onValueChange = { itemsCsv = it }, label = { Text("Skills (comma-separated)") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(category, itemsCsv, initial.category.ifBlank { null }) },
                enabled = category.isNotBlank() && itemsCsv.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EditProjectDialog(
    initial: ProjectItem,
    onDismiss: () -> Unit,
    onSave: (ProjectItem) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var url by remember { mutableStateOf(initial.url) }
    var desc by remember { mutableStateOf(initial.description) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Add Project" else "Edit Project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Project Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("URL (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(initial.copy(name = name.trim(), url = url.trim(), description = desc.trim())) },
                enabled = name.isNotBlank() && desc.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EditEducationDialog(
    initial: EducationItem,
    onDismiss: () -> Unit,
    onSave: (EducationItem) -> Unit
) {
    var degree by remember { mutableStateOf(initial.degree) }
    var institution by remember { mutableStateOf(initial.institution) }
    var dates by remember { mutableStateOf(initial.dates) }
    var details by remember { mutableStateOf(initial.details) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Add Education" else "Edit Education") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = degree, onValueChange = { degree = it }, label = { Text("Degree") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = institution, onValueChange = { institution = it }, label = { Text("Institution") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = dates, onValueChange = { dates = it }, label = { Text("Dates (e.g., 2016 - 2020)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Honors / Details (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            degree = degree.trim(),
                            institution = institution.trim(),
                            dates = dates.trim(),
                            details = details.trim()
                        )
                    )
                },
                enabled = degree.isNotBlank() && institution.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun EditFaqDialog(
    initial: FaqItem,
    onDismiss: () -> Unit,
    onSave: (FaqItem) -> Unit
) {
    var question by remember { mutableStateOf(initial.question) }
    var answer by remember { mutableStateOf(initial.answer) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Add FAQ Snippet" else "Edit FAQ Snippet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = question, onValueChange = { question = it }, label = { Text("Label / Question (e.g., Work Auth)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = answer, onValueChange = { answer = it }, label = { Text("Answer for 1-Tap Copy") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(initial.copy(question = question.trim(), answer = answer.trim())) },
                enabled = question.isNotBlank() && answer.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
