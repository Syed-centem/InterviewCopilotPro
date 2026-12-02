package com.interviewcopilot.feature.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.interviewcopilot.core.model.StarStory
import com.interviewcopilot.core.ui.RichAnswerBody
import kotlinx.coroutines.launch

@Composable
fun VaultScreen(
    onPracticeQuestion: (String) -> Unit = {},
    viewModel: VaultViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showNewPersonaDialog by remember { mutableStateOf(false) }
    var showNewStarDialog by remember { mutableStateOf(false) }
    var editingStory by remember { mutableStateOf<StarStory?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Persona & Knowledge Vault",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            OutlinedButton(onClick = { showNewPersonaDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" New Role")
            }
        }

        // Persona Switcher Pills
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.personas, key = { it.id }) { persona ->
                val selected = persona.id == state.activePersona?.id
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectPersona(persona.id) },
                    label = { Text(persona.name, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF065F46),
                        selectedLabelColor = Color(0xFF6EE7B7),
                        containerColor = Color(0xFF111827),
                        labelColor = Color(0xFFCBD5E1)
                    )
                )
            }
        }

        state.statusMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0F172A),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(msg, color = Color(0xFF34D399), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::dismissStatus) {
                        Text("OK", color = Color(0xFF94A3B8))
                    }
                }
            }
        }

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color(0xFF09090B),
            contentColor = Color(0xFF34D399)
        ) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Profile & JD") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("STAR Bank (${state.starStories.size})") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Top 15 Prep") })
        }

        when (selectedTab) {
            0 -> ProfileEditorTab(state = state, onSave = viewModel::saveActivePersonaDetails)
            1 -> StarBankTab(
                state = state,
                onAddClick = { showNewStarDialog = true },
                onEdit = { editingStory = it },
                onDelete = viewModel::deleteStarStory
            )
            2 -> PredictedQuestionsTab(
                state = state,
                onGenerate = viewModel::predictTop15Questions,
                onPracticeQuestion = onPracticeQuestion
            )
        }
    }

    if (showNewPersonaDialog) {
        NewPersonaDialog(
            onCreate = { name, role ->
                viewModel.createPersona(name, role)
                showNewPersonaDialog = false
            },
            onDismiss = { showNewPersonaDialog = false }
        )
    }

    if (showNewStarDialog || editingStory != null) {
        NewStarStoryDialog(
            initialStory = editingStory,
            onSave = { id, title, tags, s, t, a, r, metrics ->
                viewModel.saveStarStory(id, title, tags, s, t, a, r, metrics)
                showNewStarDialog = false
                editingStory = null
            },
            onDismiss = {
                showNewStarDialog = false
                editingStory = null
            }
        )
    }
}

@Composable
private fun ProfileEditorTab(
    state: VaultUiState,
    onSave: (String, String, String, String, String) -> Unit
) {
    val active = state.activePersona ?: return
    var name by remember(active.id) { mutableStateOf(active.name) }
    var role by remember(active.id) { mutableStateOf(active.roleTitle) }
    var resume by remember(active.id) { mutableStateOf(active.resumeText) }
    var jd by remember(active.id) { mutableStateOf(active.jobDescription) }
    var notes by remember(active.id) { mutableStateOf(active.companyNotes) }

    LaunchedEffect(active.id, active.updatedAtMs) {
        name = active.name
        role = active.roleTitle
        resume = active.resumeText
        jd = active.jobDescription
        notes = active.companyNotes
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importFeedback by remember { mutableStateOf<String?>(null) }

    val resumePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                importFeedback = "Extracting resume text…"
                val res = ResumeDocumentParser.extractText(context, uri)
                res.onSuccess { extracted ->
                    if (extracted.isNotBlank()) {
                        resume = extracted
                        onSave(name, role, extracted, jd, notes)
                        importFeedback = "Imported ${extracted.length} chars from file ✓"
                    } else {
                        importFeedback = "Selected file contained no selectable text."
                    }
                }.onFailure { err ->
                    importFeedback = "Import failed: ${err.localizedMessage}"
                }
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color(0xFFE2E8F0),
        focusedBorderColor = Color(0xFF34D399),
        unfocusedBorderColor = Color(0xFF27272A),
        focusedLabelColor = Color(0xFF34D399),
        unfocusedLabelColor = Color(0xFF94A3B8)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        item {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Persona Name") },
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors
            )
        }
        item {
            OutlinedTextField(
                value = role,
                onValueChange = { role = it },
                label = { Text("Target Role Title") },
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        resumePicker.launch(arrayOf("application/pdf", "text/plain", "text/markdown"))
                    }
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF38BDF8))
                    Text(" Import Resume (PDF / TXT)", color = Color(0xFF38BDF8), fontSize = 12.sp)
                }
            }
            importFeedback?.let { msg ->
                Text(msg, color = Color(0xFF34D399), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item {
            OutlinedTextField(
                value = resume,
                onValueChange = { resume = it },
                label = { Text("Resume & Metrics") },
                minLines = 5,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors
            )
        }
        item {
            OutlinedTextField(
                value = jd,
                onValueChange = { jd = it },
                label = { Text("Job Description") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors
            )
        }
        item {
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Company Values / Interviewer Notes") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors
            )
        }
        item {
            val totalChars = resume.length + jd.length + notes.length
            val cacheEligible = totalChars >= 4500
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (cacheEligible) Color(0xFF031A13) else Color(0xFF0B1120),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (cacheEligible) {
                        "Context Payload: $totalChars chars • Gemini Context Cache Eligible ✓"
                    } else {
                        "Context Payload: $totalChars chars • Direct SystemInstruction Mode"
                    },
                    color = if (cacheEligible) Color(0xFF6EE7B7) else Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
        item {
            Button(
                onClick = { onSave(name, role, resume, jd, notes) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399), contentColor = Color.Black)
            ) {
                Icon(Icons.Default.Save, contentDescription = null)
                Text(" Save Knowledge Vault", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StarBankTab(
    state: VaultUiState,
    onAddClick: () -> Unit,
    onEdit: (StarStory) -> Unit,
    onDelete: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = onAddClick,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color.Black)
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(" Add STAR Project Story", fontWeight = FontWeight.Bold)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.starStories, key = { it.id }) { story ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0A0A0A),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(story.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onEdit(story) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color(0xFF38BDF8))
                            }
                            IconButton(onClick = { onDelete(story.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFF87171))
                            }
                        }
                        if (story.tags.isNotBlank()) {
                            Text("Tags: ${story.tags}", color = Color(0xFF38BDF8), fontSize = 11.sp)
                        }
                        Text("[S] ${story.situation}", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                        Text("[T] ${story.task}", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                        Text("[A] ${story.action}", color = Color(0xFFCBD5E1), fontSize = 12.sp)
                        Text("[R] ${story.result}", color = Color(0xFF6EE7B7), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PredictedQuestionsTab(
    state: VaultUiState,
    onGenerate: () -> Unit,
    onPracticeQuestion: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(state.predictedQuestions, searchQuery) {
        if (searchQuery.isBlank()) state.predictedQuestions
        else state.predictedQuestions.filter {
            it.question.contains(searchQuery, ignoreCase = true) ||
                it.category.name.contains(searchQuery, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = onGenerate,
            enabled = !state.isPredicting,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399), contentColor = Color.Black)
        ) {
            if (state.isPredicting) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                Text(" Analyzing Resume + JD…", fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Text(" Predict Top 15 Likely Questions", fontWeight = FontWeight.Bold)
            }
        }

        if (state.predictedQuestions.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Filter questions or category") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color(0xFFE2E8F0),
                    focusedBorderColor = Color(0xFF34D399),
                    unfocusedBorderColor = Color(0xFF27272A)
                )
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0A0A0A),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFF1F2937), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.category.name, color = Color(0xFF38BDF8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            TextButton(onClick = { onPracticeQuestion(item.question) }) {
                                Text("Practice →", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(item.question, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        item.suggestedAnchors.forEach { anchor ->
                            Text("• $anchor", color = Color(0xFF6EE7B7), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(2.dp))
                        RichAnswerBody(
                            text = item.suggestedAnswer,
                            fontSizeSp = 13.5f,
                            showCodeCopyButton = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewPersonaDialog(
    onCreate: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = { Text("New Interview Persona", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Profile Name (e.g. Staff Backend)") })
                OutlinedTextField(value = role, onValueChange = { role = it }, label = { Text("Target Role Title") })
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name, role) }) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun NewStarStoryDialog(
    initialStory: StarStory? = null,
    onSave: (Long, String, String, String, String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(initialStory?.id) { mutableStateOf(initialStory?.title.orEmpty()) }
    var tags by remember(initialStory?.id) { mutableStateOf(initialStory?.tags.orEmpty()) }
    var s by remember(initialStory?.id) { mutableStateOf(initialStory?.situation.orEmpty()) }
    var t by remember(initialStory?.id) { mutableStateOf(initialStory?.task.orEmpty()) }
    var a by remember(initialStory?.id) { mutableStateOf(initialStory?.action.orEmpty()) }
    var r by remember(initialStory?.id) { mutableStateOf(initialStory?.result.orEmpty()) }
    var metrics by remember(initialStory?.id) { mutableStateOf(initialStory?.metrics.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = { Text(if (initialStory == null) "Add STAR Story" else "Edit STAR Story", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Story Title") })
                OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (conflict, scale, leadership)") })
                OutlinedTextField(value = s, onValueChange = { s = it }, label = { Text("Situation") })
                OutlinedTextField(value = t, onValueChange = { t = it }, label = { Text("Task") })
                OutlinedTextField(value = a, onValueChange = { a = it }, label = { Text("Action") })
                OutlinedTextField(value = r, onValueChange = { r = it }, label = { Text("Result") })
                OutlinedTextField(value = metrics, onValueChange = { metrics = it }, label = { Text("Key Metrics") })
            }
        },
        confirmButton = {
            Button(onClick = { onSave(initialStory?.id ?: 0L, title, tags, s, t, a, r, metrics) }) { Text("Save Story") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
