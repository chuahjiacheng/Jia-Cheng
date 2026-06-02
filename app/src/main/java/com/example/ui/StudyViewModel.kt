package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import android.util.Log

data class ChatMessage(
    val sender: String, // "student" or "assistant"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

class StudyViewModel(application: Application) : AndroidViewModel(application) {

    private val db = StudyDatabase.getDatabase(application)
    private val repository = StudyRepository(db.studyDao())

    // --- Exposed UX state ---

    val allSessions: StateFlow<List<StudySessionEntity>> = repository.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentSessionId = MutableStateFlow<Long?>(null)
    val currentSessionId: StateFlow<Long?> = _currentSessionId.asStateFlow()

    val currentFullyPopulatedSession: StateFlow<FullyPopulatedSession?> = _currentSessionId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.getSessionFlow(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    // Timer states
    private val _timerSeconds = MutableStateFlow(600) // 10 minutes = 600s
    val timerSeconds: StateFlow<Int> = _timerSeconds.asStateFlow()
    private val _isTimerRunning = MutableStateFlow(false)
    val isTimerRunning: StateFlow<Boolean> = _isTimerRunning.asStateFlow()
    private var timerJob: Job? = null

    // Collapsible material panel state
    val isNotesPanelOpen = MutableStateFlow(false)

    // Current answer submission feedback state
    private val _lastEvaluation = MutableStateFlow<AnswerEvaluationResponse?>(null)
    val lastEvaluation: StateFlow<AnswerEvaluationResponse?> = _lastEvaluation.asStateFlow()

    // Tracking active list during testing phases
    private val _retestQueue = MutableStateFlow<List<StudyQuestionEntity>>(emptyList())
    val retestQueue: StateFlow<List<StudyQuestionEntity>> = _retestQueue.asStateFlow()
    private val _retestQueueIndex = MutableStateFlow(0)
    val retestQueueIndex: StateFlow<Int> = _retestQueueIndex.asStateFlow()

    fun dismissError() {
        _errorMessage.value = null
    }

    fun showCustomError(msg: String) {
        _errorMessage.value = msg
    }

    // Study Mode select state (EXHAUSTIVE, SPEEDRUN, MODERATE)
    val selectedStudyMode = MutableStateFlow("MODERATE")

    fun processPdfFile(uri: Uri, onCompleted: (String) -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                // Try extracting standard text stream first
                var text = ""
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                    text = FileExtractionUtil.extractTextFromPdf(stream)
                }

                // If text stream is empty, or placeholder is returned, run the multimodal OCR
                if (text.isBlank() || text.contains("No readable text extracted") || text.length < 150) {
                    _errorMessage.value = "Performing advanced visual scanning (Gemini OCR) on PDF pages..."
                    val images64 = getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        FileExtractionUtil.renderPdfPagesAsBase64Jpegs(getApplication(), stream)
                    } ?: emptyList()

                    if (images64.isNotEmpty()) {
                        val ocrText = repository.extractTextFromPdfImages(images64)
                        if (ocrText.isNotBlank()) {
                            text = ocrText
                            _errorMessage.value = "Successfully scanned and transcribed PDF visual pages!"
                        } else {
                            _errorMessage.value = "Visual scanning returned no text. Please ensure the PDF has legible content."
                        }
                    } else {
                        _errorMessage.value = "Empty PDF. Unable to render pages."
                    }
                }
                
                onCompleted(text)
            } catch (e: Exception) {
                _errorMessage.value = "Failed to process PDF file: ${e.localizedMessage}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    // --- Study Actions ---

    fun onNotesPasted(text: String) {
        if (text.isBlank()) {
            _errorMessage.value = "Pastes cannot be empty. Please input or upload your notes!"
            return
        }
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val newId = repository.createNewSession(text, selectedStudyMode.value)
                _currentSessionId.value = newId
                _chatMessages.value = listOf(
                    ChatMessage("assistant", "Hi there! Welcome to StudyLock. I've prepared your custom ${selectedStudyMode.value.lowercase()} active recall session!\n\nFirst, please spend a bit of time carefully reading through the source material in the notes section. Let me know when you're finished!")
                )
            } catch (e: Exception) {
                _errorMessage.value = "Failed to evaluate materials. Error: ${e.localizedMessage ?: "Connection Timeout"}. Please try again."
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun onReadRereadFinished() {
        val sessionId = _currentSessionId.value ?: return
        viewModelScope.launch {
            _isLoading.value = true
            try {
                repository.updateSessionPhase(sessionId, "CHAT")
                _chatMessages.value = _chatMessages.value + ChatMessage("assistant", "Awesome! Would you like to start the active recall test now, or do you have any quick questions about this material first? Go ahead and ask me, otherwise tap 'Start Active Recall Test' below!")
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun askQuestionAboutContent(messageText: String) {
        val sessionId = _currentSessionId.value ?: return
        if (messageText.isBlank()) return
        
        viewModelScope.launch {
            _chatMessages.value = _chatMessages.value + ChatMessage("student", messageText)
            _isLoading.value = true
            try {
                val historyList = _chatMessages.value.map { mapOf("role" to it.sender, "text" to it.text) }
                val response = repository.sendChatQuery(sessionId, historyList, messageText)
                _chatMessages.value = _chatMessages.value + ChatMessage("assistant", response)
            } catch (e: Exception) {
                _chatMessages.value = _chatMessages.value + ChatMessage("assistant", "I had standard connection trouble studying that question. Let's move on to active recall testing!")
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun proceedToBrainDumpOffer() {
        val sessionId = _currentSessionId.value ?: return
        viewModelScope.launch {
            repository.updateSessionPhase(sessionId, "BRAINDUMP_OFFER")
        }
    }

    // Timer countdown logic
    fun startBrainDumpTimer() {
        val sessionId = _currentSessionId.value ?: return
        _timerSeconds.value = 600
        _isTimerRunning.value = true
        
        viewModelScope.launch {
            repository.updateSessionPhase(sessionId, "BRAINDUMP_ACTIVE")
        }

        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (_timerSeconds.value > 0 && _isTimerRunning.value) {
                delay(1000)
                _timerSeconds.value -= 1
            }
            if (_timerSeconds.value == 0) {
                _isTimerRunning.value = false
                _errorMessage.value = "Time is up! Let's review what you've compiled in your dump."
            }
        }
    }

    fun submitBrainDump(text: String) {
        val sessionId = _currentSessionId.value ?: return
        timerJob?.cancel()
        _isTimerRunning.value = false
        _isLoading.value = true
        _errorMessage.value = null
        
        viewModelScope.launch {
            try {
                val feedback = repository.submitBrainDump(sessionId, text)
                Log.d("VM", "Dump review finished: $feedback")
            } catch (e: Exception) {
                _errorMessage.value = "Connection issues loading analysis: ${e.localizedMessage}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun skipBrainDump() {
        val sessionId = _currentSessionId.value ?: return
        viewModelScope.launch {
            _isLoading.value = true
            try {
                repository.skipBrainDump(sessionId)
                _lastEvaluation.value = null
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun startRecallTestingPhase() {
        val sessionId = _currentSessionId.value ?: return
        viewModelScope.launch {
            repository.startActiveRecallTest(sessionId)
            _lastEvaluation.value = null
        }
    }

    fun submitQuestionAnswer(answer: String, question: StudyQuestionEntity) {
        val sessionId = _currentSessionId.value ?: return
        if (answer.isBlank()) {
            _errorMessage.value = "Please write a response first!"
            return
        }
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val eval = repository.evaluateQuestionAnswer(sessionId, question.id, answer)
                _lastEvaluation.value = eval
            } catch (e: Exception) {
                _errorMessage.value = "Failed to evaluate answer. Please try again."
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun handleStudentUnsure(question: StudyQuestionEntity) {
        val sessionId = _currentSessionId.value ?: return
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val eval = repository.evaluateQuestionAnswer(sessionId, question.id, "I am unsure")
                _lastEvaluation.value = eval
            } catch (e: Exception) {
                _errorMessage.value = "Failed to process unsure state."
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun skipQuestion(question: StudyQuestionEntity) {
        val sessionId = _currentSessionId.value ?: return
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val eval = repository.evaluateQuestionAnswer(sessionId, question.id, "Skipped")
                _lastEvaluation.value = eval
            } catch (e: Exception) {
                _errorMessage.value = "Failed to process skip state."
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun proceedToNextStandardQuestion() {
        _lastEvaluation.value = null
        val sessionId = _currentSessionId.value ?: return
        val current = currentFullyPopulatedSession.value ?: return
        
        val standardQuests = current.questions.filter { !it.isIntegrative }
        val currentQuestIdx = current.session.currentQuestionIndex
        
        if (currentQuestIdx + 1 < standardQuests.size) {
            val nextQuest = standardQuests[currentQuestIdx + 1]
            viewModelScope.launch {
                repository.advanceTestingIndices(
                    sessionId,
                    nextBlockIdx = nextQuest.blockIndex ?: 0,
                    nextQuestionIdx = currentQuestIdx + 1
                )
            }
        } else {
            // Check if there are integrative questions to proceed with
            val integratives = current.questions.filter { it.isIntegrative }
            viewModelScope.launch {
                if (integratives.isNotEmpty()) {
                    repository.updateSessionPhase(sessionId, "INTEGRATIVE")
                    repository.advanceTestingIndices(sessionId, 0, 0)
                } else {
                    prepareOrSkipRetests(current)
                }
            }
        }
    }

    fun submitIntegrativeAnswer(answer: String, question: StudyQuestionEntity) {
        submitQuestionAnswer(answer, question)
    }

    fun proceedToNextIntegrativeQuestion() {
        _lastEvaluation.value = null
        val sessionId = _currentSessionId.value ?: return
        val current = currentFullyPopulatedSession.value ?: return
        
        val integratives = current.questions.filter { it.isIntegrative }
        val currentQuestIdx = current.session.currentQuestionIndex // reuses currentQuestionIndex
        
        if (currentQuestIdx + 1 < integratives.size) {
            viewModelScope.launch {
                repository.advanceTestingIndices(sessionId, 0, currentQuestIdx + 1)
            }
        } else {
            viewModelScope.launch {
                prepareOrSkipRetests(current)
            }
        }
    }

    private suspend fun prepareOrSkipRetests(current: FullyPopulatedSession) {
        val sessionId = current.session.id
        // Find questions where the student got incorrect, partial, or unsure status
        val failed = current.questions.filter { 
            it.evaluationStatus != "CORRECT" && it.studentAnswer != null 
        }
        
        if (failed.isNotEmpty()) {
            _retestQueue.value = failed
            _retestQueueIndex.value = 0
            repository.updateSessionPhase(sessionId, "RETEST")
        } else {
            repository.finishSession(sessionId)
        }
    }

    fun submitRetestAnswer(answer: String, question: StudyQuestionEntity) {
        if (answer.isBlank()) {
            _errorMessage.value = "Please write a response first!"
            return
        }
        viewModelScope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                // Submit evaluation of retest response
                val eval = repository.evaluateQuestionAnswer(currentSessionId.value!!, question.id, answer)
                _lastEvaluation.value = eval
            } catch (e: Exception) {
                _errorMessage.value = "Failed to evaluate retested answer."
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun proceedToNextRetest() {
        _lastEvaluation.value = null
        val nextIdx = _retestQueueIndex.value + 1
        if (nextIdx < _retestQueue.value.size) {
            _retestQueueIndex.value = nextIdx
        } else {
            // Evaluated the entire gaps queue! Check if there's any remaining failed items left for final review, then complete!
            viewModelScope.launch {
                val sessionId = _currentSessionId.value ?: return@launch
                repository.finishSession(sessionId)
            }
        }
    }

    fun selectExistingSession(sessionId: Long) {
        _currentSessionId.value = sessionId
        _lastEvaluation.value = null
        _chatMessages.value = emptyList()
    }

    fun exitCurrentSession() {
        _currentSessionId.value = null
        _lastEvaluation.value = null
        _chatMessages.value = emptyList()
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteSessionById(sessionId)
            if (_currentSessionId.value == sessionId) {
                _currentSessionId.value = null
            }
        }
    }

    override fun onCleared() {
        timerJob?.cancel()
        super.onCleared()
    }
}
