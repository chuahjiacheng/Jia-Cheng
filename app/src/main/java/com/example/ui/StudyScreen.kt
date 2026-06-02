package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FullyPopulatedSession
import com.example.data.StudySessionEntity
import com.example.data.StudyQuestionEntity
import com.example.data.StudyBlockEntity

@Composable
fun StudyScreen(
    viewModel: StudyViewModel,
    modifier: Modifier = Modifier
) {
    val currentSessionId by viewModel.currentSessionId.collectAsStateWithLifecycle()
    val sessionData by viewModel.currentFullyPopulatedSession.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val error by viewModel.errorMessage.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (currentSessionId != null) {
                StudyTopAppBar(
                    hasSession = true,
                    sessionTitle = sessionData?.session?.title ?: "Recall Session",
                    onExit = { viewModel.exitCurrentSession() }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (currentSessionId == null) {
                // HOME BOARD (Paste notes and session list)
                StudyHomeBoard(viewModel)
            } else {
                sessionData?.let { data ->
                    // ACTIVE SESSION BOARD
                    ActiveSessionBoard(data, viewModel)
                }
            }

            // Central loading overlay
            if (isLoading && currentSessionId == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f))
                        .clickable(enabled = false) {},
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(modifier = Modifier.testTag("loading_spinner"))
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Consulting Study Coach...",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Error snackbar/dialog
            error?.let { msg ->
                AlertDialog(
                    onDismissRequest = { viewModel.dismissError() },
                    confirmButton = {
                        TextButton(onClick = { viewModel.dismissError() }) {
                            Text("OK")
                        }
                    },
                    title = { Text("Notice") },
                    text = { Text(msg) }
                )
            }
        }
    }
}

// --- Dynamic Header Bar ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyTopAppBar(
    hasSession: Boolean,
    sessionTitle: String,
    onExit: () -> Unit
) {
    val displayTitle = if (sessionTitle == "Recall Prep" || sessionTitle.isBlank()) "Recall Session" else sessionTitle
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface
        ),
        title = {
            Text(
                text = displayTitle,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1
            )
        },
        navigationIcon = {
            if (hasSession) {
                IconButton(onClick = onExit, modifier = Modifier.testTag("exit_session_button")) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Exit active recall session",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    )
}

// --- Home Board View ---
@Composable
fun StudyHomeBoard(viewModel: StudyViewModel) {
    val sessions by viewModel.allSessions.collectAsStateWithLifecycle()
    var pastedNotesText by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            viewModel.processPdfFile(it) { text ->
                if (text.isNotBlank()) {
                    pastedNotesText = if (pastedNotesText.isBlank()) text else "$pastedNotesText\n\n$text"
                }
            }
        }
    }

    val docxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            try {
                context.contentResolver.openInputStream(it)?.use { stream ->
                    val text = FileExtractionUtil.extractTextFromDocx(stream)
                    pastedNotesText = if (pastedNotesText.isBlank()) text else "$pastedNotesText\n\n$text"
                }
            } catch (e: Exception) {
                viewModel.showCustomError("Failed to extract DOCX: ${e.localizedMessage}")
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            // Welcome Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Recall Assistant",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Paste your notes or textbook material below. Our study coach will structure active recall blocks, run self-testing diagnostics, enforce brain dumps, and systematically address your gaps!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }

        item {
            // Material input area
            Text(
                text = "Assemble Study Material Notes",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = pastedNotesText,
                onValueChange = { pastedNotesText = it },
                label = { Text("Paste your IGCSE notes here...") },
                placeholder = { Text("Science diagrams information, historical details, or custom curriculum content...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .testTag("notes_input_field"),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                shape = RoundedCornerShape(12.dp)
            )
        }

        item {
            // Document Extraction Upload Buttons
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { pdfLauncher.launch("application/pdf") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier.weight(1f).testTag("upload_pdf_file_button")
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "Add PDF", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Upload PDF File", fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                    Button(
                        onClick = { docxLauncher.launch("application/vnd.openxmlformats-officedocument.wordprocessingml.document") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier.weight(1f).testTag("upload_docx_file_button")
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "Add DOCX", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Upload DOCX File", fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                }
                Text(
                    text = "✨ Supports selectable text, scanned PDF pages, & handwritten notes! If no selectable text stream is found, the assistant automatically renders pages and uses Gemini Multimodal OCR to extract information.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    textAlign = TextAlign.Start
                )
            }
        }

        item {
            // Mode selection UI (Exhaustive, Speedrun, Moderate)
            Text(
                text = "Select Active Recall Mode",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            val currentMode by viewModel.selectedStudyMode.collectAsStateWithLifecycle()
            
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Exhaustive Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectedStudyMode.value = "EXHAUSTIVE" },
                    colors = CardDefaults.cardColors(
                        containerColor = if (currentMode == "EXHAUSTIVE") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (currentMode == "EXHAUSTIVE"),
                            onClick = { viewModel.selectedStudyMode.value = "EXHAUSTIVE" }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Exhaustive Recall", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Extremely thorough. Includes minor details, factoids, and deeper definitions.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Moderate Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectedStudyMode.value = "MODERATE" },
                    colors = CardDefaults.cardColors(
                        containerColor = if (currentMode == "MODERATE") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (currentMode == "MODERATE"),
                            onClick = { viewModel.selectedStudyMode.value = "MODERATE" }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Moderate Recall (Recommended)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Balanced session testing key exam points alongside select details.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Speedrun Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectedStudyMode.value = "SPEEDRUN" },
                    colors = CardDefaults.cardColors(
                        containerColor = if (currentMode == "SPEEDRUN") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (currentMode == "SPEEDRUN"),
                            onClick = { viewModel.selectedStudyMode.value = "SPEEDRUN" }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Speedrun Recall", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("Rapid review testing ONLY the main critical takeaways and high-yield concepts.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        item {
            // Main Button
            Button(
                onClick = { viewModel.onNotesPasted(pastedNotesText) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("analyze_notes_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Launch")
                Spacer(modifier = Modifier.width(8.dp))
                Text("Process Materials & Start Session", fontWeight = FontWeight.Bold)
            }
        }

        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                text = "Past Recalls & Active Logs",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (sessions.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "History empty. Paste notes above to kick off your first recall session!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.Gray,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(sessions, key = { it.id }) { sess ->
                SessionHistoryItem(sess, onDelete = { viewModel.deleteSession(sess.id) }, onResume = { viewModel.selectExistingSession(sess.id) })
            }
        }
    }
}

@Composable
fun SessionHistoryItem(
    session: StudySessionEntity,
    onDelete: () -> Unit,
    onResume: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onResume)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Subject tag
                    val badgeColor = when (session.subjectType) {
                        "Science" -> Color(0xFFE2F3E5)
                        "History" -> Color(0xFFFDF0D5)
                        else -> Color(0xFFE9ECEF)
                    }
                    val badgeTextColor = when (session.subjectType) {
                        "Science" -> Color(0xFF2E7D32)
                        "History" -> Color(0xFF8D5B4C)
                        else -> Color(0xFF495057)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(session.subjectType, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = badgeTextColor)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = session.currentPhase,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = session.title,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Score: ${session.activeRecallScore}/${session.activeRecallTotal} recalled",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }
            Row {
                IconButton(onClick = onResume, modifier = Modifier.testTag("resume_session_${session.id}")) {
                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Resume Session", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_session_${session.id}")) {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete Session", tint = Color.Red.copy(alpha = 0.7f))
                }
            }
        }
    }
}

// --- Active Session Board Coordinator ---
@Composable
fun ActiveSessionBoard(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    val phase = data.session.currentPhase
    val isNotesOpen by viewModel.isNotesPanelOpen.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        // Visual Progress Stepper indicator
        PhaseStepper(phase)

        Box(modifier = Modifier.weight(1f)) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Main Interactive Area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    when (phase) {
                        "REREAD" -> StudyRereadPhase(data, viewModel)
                        "CHAT" -> StudyChatPhase(data, viewModel)
                        "BRAINDUMP_OFFER" -> StudyBrainDumpOfferPhase(data, viewModel)
                        "BRAINDUMP_ACTIVE" -> StudyBrainDumpActivePhase(data, viewModel)
                        "BRAINDUMP_REVIEW" -> StudyBrainDumpReviewPhase(data, viewModel)
                        "TESTING" -> StudyActiveRecallTestPhase(data, viewModel)
                        "INTEGRATIVE" -> StudyIntegrativePhase(data, viewModel)
                        "RETEST" -> StudyRetestGapsPhase(data, viewModel)
                        "COMPLETED" -> StudyCompletedPhase(data, viewModel)
                        else -> StudyRereadPhase(data, viewModel)
                    }
                }

                // Collapsible notes sidebar (ideal for wide screens and easy lookup during targeted reviews)
                AnimatedVisibility(
                    visible = isNotesOpen,
                    enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                    exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                    modifier = Modifier.fillMaxHeight()
                ) {
                    StudyNotesSidebar(data, onToggle = { viewModel.isNotesPanelOpen.value = !isNotesOpen })
                }
            }

            // Quick Floating button for Peeking Notes (only active in relevant study steps)
            if (!isNotesOpen && phase != "PASTE" && phase != "BRAINDUMP_ACTIVE") {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    FloatingActionButton(
                        onClick = { viewModel.isNotesPanelOpen.value = true },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.testTag("peek_notes_fab")
                    ) {
                        Icon(imageVector = Icons.Default.List, contentDescription = "Peek Study Reference Notes")
                    }
                }
            }
        }
    }
}

// --- Stepper UI ---
@Composable
fun PhaseStepper(currentPhase: String) {
    val phases = listOf("READ", "GATHER", "DUMP", "TEST", "RETEST", "DONE")
    val activeIndex = when (currentPhase) {
        "REREAD" -> 0
        "CHAT" -> 1
        "BRAINDUMP_OFFER", "BRAINDUMP_ACTIVE", "BRAINDUMP_REVIEW" -> 2
        "TESTING", "INTEGRATIVE" -> 3
        "RETEST" -> 4
        "COMPLETED" -> 5
        else -> 0
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
        shape = RoundedCornerShape(0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            phases.forEachIndexed { index, step ->
                val isActive = index == activeIndex
                val isDone = index < activeIndex
                
                val itemBg = when {
                    isActive -> MaterialTheme.colorScheme.primary
                    isDone -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val textColor = when {
                    isActive || isDone -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(itemBg)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = step,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                }
            }
        }
    }
}

// --- Core Study Notes Sidebar ---
@Composable
fun StudyNotesSidebar(
    data: FullyPopulatedSession,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier
            .width(300.dp)
            .fillMaxHeight(),
        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 8.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Source Material (Peek)",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                IconButton(onClick = onToggle) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "Full Learning Text:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = data.session.pastedText,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                item {
                    HorizontalDivider()
                    Text(
                        text = "Recall Block Breakdowns:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                items(data.blocks) { blk ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Block ${blk.blockIndex + 1}: ${blk.title}",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = blk.content, fontSize = 11.sp, lineHeight = 15.sp)
                            
                            val terms = blk.getKeyTerms()
                            if (terms.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("Key Terms:", fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    terms.take(3).forEach { t ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            Text(t, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ================= PHASE SCREENS =================

// --- PHASE 1: REREAD ---
@Composable
fun StudyRereadPhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.Info, contentDescription = "Important", tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Step 1: Read Through Material Thoroughly",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                Box(modifier = Modifier.weight(1f)) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item {
                            Text(
                                text = data.session.pastedText,
                                style = MaterialTheme.typography.bodyLarge,
                                lineHeight = 24.sp
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = { viewModel.onReadRereadFinished() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("reread_done_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(imageVector = Icons.Default.Check, contentDescription = "Done")
            Spacer(modifier = Modifier.width(8.dp))
            Text("I've finished reading through!", fontWeight = FontWeight.Bold)
        }
    }
}

// --- PHASE 2: CHAT CONVERSATION ---
@Composable
fun StudyChatPhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    val messages by viewModel.chatMessages.collectAsStateWithLifecycle()
    var currentReplyText by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Chat Header instruction card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "Clarification Board - Ask anything first!",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontSize = 13.sp
                )
                Text(
                    text = "Ask quick questions about the text, or proceed straight to Active Testing when you feel ready.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                )
            }
        }

        // Messages scrolling field
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages) { msg ->
                    val isAssistant = msg.sender == "assistant"
                    val bcolor = if (isAssistant) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                    val tcolor = if (isAssistant) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                    val align = if (isAssistant) Alignment.Start else Alignment.End

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = align
                    ) {
                        Text(
                            text = if (isAssistant) "Study Coach" else "Student",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Gray,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                        Box(
                            modifier = Modifier
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 12.dp,
                                        topEnd = 12.dp,
                                        bottomStart = if (isAssistant) 0.dp else 12.dp,
                                        bottomEnd = if (isAssistant) 12.dp else 0.dp
                                    )
                                )
                                .background(bcolor)
                                .padding(12.dp)
                                .widthIn(max = 260.dp)
                        ) {
                            Text(text = msg.text, fontSize = 13.sp, color = tcolor)
                        }
                    }
                }
            }
        }

        // Message controls input field
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = currentReplyText,
                onValueChange = { currentReplyText = it },
                placeholder = { Text("Ask a question about the notes...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input_field"),
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send)
            )

            IconButton(
                onClick = {
                    if (currentReplyText.isNotBlank()) {
                        viewModel.askQuestionAboutContent(currentReplyText)
                        currentReplyText = ""
                        focusManager.clearFocus()
                    }
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .size(48.dp)
                    .testTag("chat_send_button")
            ) {
                Icon(imageVector = Icons.Default.Send, contentDescription = "Send Ask Query", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }

        // Stepping confirmation buttons
        Button(
            onClick = { viewModel.proceedToBrainDumpOffer() },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("start_testing_trigger_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Test")
            Spacer(modifier = Modifier.width(8.dp))
            Text("Ready! Proceed to Active Recall", fontWeight = FontWeight.Bold)
        }
    }
}

// --- PHASE 3: BRAINDUMP OFFER ---
@Composable
fun StudyBrainDumpOfferPhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = "Brain Dump Offer",
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Warm-Up: 10-Minute Brain Dump",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Highly recommended for Year 8 exams!\nWriting down everything you can remember from memory FIRST primes your brain and makes active recall testing significantly more effective.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = Color.Gray,
            lineHeight = 20.sp
        )
        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = { viewModel.startBrainDumpTimer() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("accept_braindump_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Yes, Let's Do the Brain Dump! (10 Min)", fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = { viewModel.skipBrainDump() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("skip_braindump_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Skip and Start Self-Testing", fontWeight = FontWeight.SemiBold)
        }
    }
}

// --- PHASE 4: BRAINDUMP ACTIVE COUNTDOWN ---
@Composable
fun StudyBrainDumpActivePhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    val secondsLeft by viewModel.timerSeconds.collectAsStateWithLifecycle()
    var currentDumpText by remember { mutableStateOf("") }

    val minStr = (secondsLeft / 60).toString().padStart(2, '0')
    val secStr = (secondsLeft % 60).toString().padStart(2, '0')

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Recall Warm-Up Active!",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Write down EVERYTHING you can remember.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
                
                // Clock layout
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "$minStr:$secStr",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        OutlinedTextField(
            value = currentDumpText,
            onValueChange = { currentDumpText = it },
            placeholder = { Text("I can remember Parameswara was from Palembang... or carbon dioxide + water yields glucose...") },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("braindump_input_field"),
            shape = RoundedCornerShape(12.dp)
        )

        Button(
            onClick = { viewModel.submitBrainDump(currentDumpText) },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("submit_braindump_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Finish & Review Dump Notes", fontWeight = FontWeight.Bold)
        }
    }
}

// --- PHASE 5: BRAINDUMP CRIT_REVIEW ---
@Composable
fun StudyBrainDumpReviewPhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Brain Dump Review",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        Text(
                            text = data.session.brainDumpFeedback ?: "Analyzing warm-up notes...",
                            style = MaterialTheme.typography.bodyLarge,
                            lineHeight = 22.sp
                        )
                    }
                }
            }
        }

        Button(
            onClick = { viewModel.startRecallTestingPhase() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("braindump_proceed_to_test"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Testing")
            Spacer(modifier = Modifier.width(8.dp))
            Text("Start targeted self-testing", fontWeight = FontWeight.Bold)
        }
    }
}

// --- PHASE 6: MAIN BLOCK TESTING IN CHUNKS ---
@Composable
fun StudyActiveRecallTestPhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    val lastEval by viewModel.lastEvaluation.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    var typedAnswer by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val standardQuestions = data.questions.filter { !it.isIntegrative }
    val currentQuestIdx = data.session.currentQuestionIndex

    if (standardQuestions.isEmpty() || currentQuestIdx >= standardQuestions.size) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Questions empty or finished standard testing.")
        }
        return
    }

    val activeQuestion = standardQuestions[currentQuestIdx]
    // Get appropriate block name
    val currentBlock = data.blocks.find { it.blockIndex == activeQuestion.blockIndex }
    val blockTitle = currentBlock?.title ?: "Content Segment"

    // Clear typed answer when question changes
    LaunchedEffect(currentQuestIdx) {
        typedAnswer = ""
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            // Block title context card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Block ${activeQuestion.blockIndex?.plus(1) ?: 1}: $blockTitle",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Question ${currentQuestIdx + 1} of ${standardQuestions.size}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                    
                    Text(
                        text = "Active Recall",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        item {
            // Core Cambridge/IGCSE test question layout
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "TUTOR DIAGNOSTIC QUESTION:",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = activeQuestion.questionText,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 22.sp
                    )
                }
            }
        }

        if (isLoading && lastEval == null) {
            item {
                Text(
                    text = "Wait a sec...",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }

        item {
            // Student typing input box
            OutlinedTextField(
                value = typedAnswer,
                onValueChange = { typedAnswer = it },
                label = { Text("Your Answer") },
                placeholder = { Text("Input your answer here") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .testTag("test_answer_input"),
                shape = RoundedCornerShape(12.dp),
                enabled = lastEval == null
            )
        }

        if (lastEval == null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.handleStudentUnsure(activeQuestion)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.weight(1f).testTag("unsure_button")
                    ) {
                        Text("I am unsure", fontSize = 11.sp)
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.skipQuestion(activeQuestion)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.weight(0.7f).testTag("skip_button")
                    ) {
                        Text("Skip", fontSize = 11.sp)
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.submitQuestionAnswer(typedAnswer, activeQuestion)
                        },
                        modifier = Modifier.weight(1.1f).testTag("submit_answer_button")
                    ) {
                        Text("Submit", fontSize = 11.sp)
                    }
                }
            }
        } else {
            // Evaluated response pane!
            item {
                lastEval?.let { ev ->
                    EvaluationResultCard(ev)
                }
            }

            // UNCERTAIN OR INACCURATE MANDATE GAP SCREEN PEAKING CONTENT HIGHLIGHT
            if (lastEval?.correctness != "CORRECT") {
                item {
                    currentBlock?.let { blk ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFFCF8E3)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reread_highlight_box")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(imageVector = Icons.Default.Warning, contentDescription = "Correction gap", tint = Color(0xFFC09853))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "💡 Take a moment to reread only the relevant section:",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = Color(0xFF8A6D3B)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = blk.content,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = Color(0xFF333333)
                                )
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = { viewModel.proceedToNextStandardQuestion() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("next_question_button")
                ) {
                    Text("Proceed")
                }
            }
        }
    }
}

// --- EVALUATION FEEDBACK BANNER REUSABLE ---
@Composable
fun EvaluationResultCard(eval: com.example.data.AnswerEvaluationResponse) {
    val containerBg = when (eval.correctness) {
        "CORRECT" -> Color(0xFFE2F3E5)
        "PARTIAL" -> Color(0xFFFFF3CD)
        else -> Color(0xFFFCE8E6)
    }
    val contentColor = when (eval.correctness) {
        "CORRECT" -> Color(0xFF1E4620)
        "PARTIAL" -> Color(0xFF856404)
        else -> Color(0xFF721C24)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerBg),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = when (eval.correctness) {
                        "CORRECT" -> Icons.Default.Check
                        "PARTIAL" -> Icons.Default.Info
                        else -> Icons.Default.Warning
                    },
                    contentDescription = eval.correctness,
                    tint = contentColor
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when (eval.correctness) {
                        "CORRECT" -> "CORRECT RESPONSE! 🎉"
                        "PARTIAL" -> "PARTIALLY CORRECT VALUE!"
                        else -> "GAP IDENTIFIED / UNSURE"
                    },
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = eval.feedback,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor
            )
            
            if (eval.improvementTips.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = contentColor.copy(alpha = 0.2f))
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "IGCSE Exam Style Tip:",
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = contentColor
                )
                Text(
                    text = eval.improvementTips,
                    fontSize = 11.sp,
                    color = contentColor.copy(alpha = 0.9f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = contentColor.copy(alpha = 0.2f))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Expected facts as per standard text:",
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = contentColor
            )
            Text(
                text = eval.idealExplanation,
                fontSize = 11.sp,
                color = contentColor.copy(alpha = 0.9f)
            )
        }
    }
}

// --- PHASE 7: INTEGRATIVE BIG CROSS-BLOCK LINKS ---
@Composable
fun StudyIntegrativePhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    val lastEval by viewModel.lastEvaluation.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    var typedAnswer by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val integrativeQuests = data.questions.filter { it.isIntegrative }
    val currentQuestIdx = data.session.currentQuestionIndex

    if (integrativeQuests.isEmpty() || currentQuestIdx >= integrativeQuests.size) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Integrative linkages compiled successfully.")
        }
        return
    }

    val activeQuestion = integrativeQuests[currentQuestIdx]

    // Clear answer on transition
    LaunchedEffect(currentQuestIdx) {
        typedAnswer = ""
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "End-Of-Session: Cross-Block Integrative linkages",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Question ${currentQuestIdx + 1} of ${integrativeQuests.size}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "INTEGRATIVE BIG-LINK QUESTION:",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = activeQuestion.questionText,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 22.sp
                    )
                }
            }
        }

        if (isLoading && lastEval == null) {
            item {
                Text(
                    text = "Wait a sec...",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }

        item {
            OutlinedTextField(
                value = typedAnswer,
                onValueChange = { typedAnswer = it },
                label = { Text("Your Answer") },
                placeholder = { Text("Input your answer here") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .testTag("integrative_answer_input"),
                shape = RoundedCornerShape(12.dp),
                enabled = lastEval == null
            )
        }

        if (lastEval == null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.handleStudentUnsure(activeQuestion)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.weight(1f).testTag("integrative_unsure_button")
                    ) {
                        Text("I am unsure", fontSize = 11.sp)
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.skipQuestion(activeQuestion)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.weight(0.7f).testTag("integrative_skip_button")
                    ) {
                        Text("Skip", fontSize = 11.sp)
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.submitIntegrativeAnswer(typedAnswer, activeQuestion)
                        },
                        modifier = Modifier.weight(1.1f).testTag("integrative_submit_button")
                    ) {
                        Text("Submit", fontSize = 11.sp)
                    }
                }
            }
        } else {
            item {
                lastEval?.let { ev ->
                    EvaluationResultCard(ev)
                }
            }

            item {
                Button(
                    onClick = { viewModel.proceedToNextIntegrativeQuestion() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("integrative_proceed_button")
                ) {
                    Text("Proceed")
                }
            }
        }
    }
}

// --- PHASE 8: TARGET GAP RETESTING IN LOOPS ---
@Composable
fun StudyRetestGapsPhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    val lastEval by viewModel.lastEvaluation.collectAsStateWithLifecycle()
    val failedQueue by viewModel.retestQueue.collectAsStateWithLifecycle()
    val failedIndex by viewModel.retestQueueIndex.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    var typedAnswer by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    if (failedQueue.isEmpty() || failedIndex >= failedQueue.size) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No remaining gaps identified.")
        }
        return
    }

    val activeQuestion = failedQueue[failedIndex]

    LaunchedEffect(failedIndex) {
        typedAnswer = ""
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF2DEDE)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Gap Remediation Retest Loop 🎯",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFA94442),
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Retesting Question ${failedIndex + 1} of ${failedQueue.size} (Only items missed previously)",
                        fontSize = 11.sp,
                        color = Color(0xFFA94442).copy(alpha = 0.8f)
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "RE-TEST DIAGNOSTIC QUESTION:",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = activeQuestion.questionText,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 22.sp
                    )
                }
            }
        }

        if (isLoading && lastEval == null) {
            item {
                Text(
                    text = "Wait a sec...",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }

        item {
            OutlinedTextField(
                value = typedAnswer,
                onValueChange = { typedAnswer = it },
                label = { Text("Your Answer") },
                placeholder = { Text("Input your answer here") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .testTag("retest_answer_input"),
                shape = RoundedCornerShape(12.dp),
                enabled = lastEval == null
            )
        }

        if (lastEval == null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.handleStudentUnsure(activeQuestion)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.weight(1f).testTag("retest_unsure_button")
                    ) {
                        Text("I am unsure", fontSize = 11.sp)
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.skipQuestion(activeQuestion)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.weight(0.7f).testTag("retest_skip_button")
                    ) {
                        Text("Skip", fontSize = 11.sp)
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.submitRetestAnswer(typedAnswer, activeQuestion)
                        },
                        modifier = Modifier.weight(1.1f).testTag("retest_submit_button")
                    ) {
                        Text("Submit", fontSize = 11.sp)
                    }
                }
            }
        } else {
            item {
                lastEval?.let { ev ->
                    EvaluationResultCard(ev)
                }
            }

            item {
                Button(
                    onClick = { viewModel.proceedToNextRetest() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("retest_proceed_button")
                ) {
                    Text("Proceed")
                }
            }
        }
    }
}

// --- PHASE 9: SUCCESS REPORT ---
@Composable
fun StudyCompletedPhase(
    data: FullyPopulatedSession,
    viewModel: StudyViewModel
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Success Trophy",
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE2F3E5))
                    .padding(16.dp),
                tint = Color(0xFF2E7D32)
            )
        }

        item {
            Text(
                text = "Recall Completed! 🎉",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Excellent attempt! You've consolidated all material chunks.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Gray,
                textAlign = TextAlign.Center
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "DIAGNOSTIC ACTIVE RECALL SCORE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${data.session.activeRecallScore} / ${data.session.activeRecallTotal}",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    val rate = if (data.session.activeRecallTotal == 0) 0f else (data.session.activeRecallScore.toFloat() / data.session.activeRecallTotal.toFloat())
                    val rankText = when {
                        rate >= 0.85f -> "A* Perfect Mastery! ⭐"
                        rate >= 0.70f -> "Strong Recall! Highly Confident"
                        rate >= 0.50f -> "Sound Understanding, some gaps closed"
                        else -> "Revision Complete! Remediation started."
                    }
                    Text(
                        text = rankText,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "IGCSE Study Coach Encouragement:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val localEncouragement = when (data.session.subjectType) {
                        "Science" -> "Splendid work reviewing these scientific mechanisms. Solidifying exact definitions like autotroph, endothermic, and chemical components secures high marks on Cambridge Lower Secondary standards!"
                        "History" -> "Fantastic causation mapping! History is built on dates, reasons and impact. Connecting Parameswara choice with Albuquerque actions cements that A* level response."
                        else -> "Keep up this amazing test-proven study flow! Research confirms active recall is 300% more effective than passive highlighting."
                    }
                    Text(
                        text = localEncouragement,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Button(
                onClick = { viewModel.exitCurrentSession() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("exit_complete_report_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Return to Study Desk", fontWeight = FontWeight.Bold)
            }
        }
    }
}
