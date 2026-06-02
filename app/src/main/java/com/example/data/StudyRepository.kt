package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import android.util.Log

class StudyRepository(
    private val studyDao: StudyDao,
    private val geminiClient: GeminiClient = GeminiClient()
) {
    val allSessions: Flow<List<StudySessionEntity>> = studyDao.getAllSessionsFlow()

    fun getSessionFlow(sessionId: Long): Flow<FullyPopulatedSession?> {
        return studyDao.getFullyPopulatedSessionFlow(sessionId)
    }

    suspend fun getSessionDirect(sessionId: Long): FullyPopulatedSession? = withContext(Dispatchers.IO) {
        studyDao.getFullyPopulatedSession(sessionId)
    }

    suspend fun createNewSession(notesText: String, mode: String): Long = withContext(Dispatchers.IO) {
        try {
            // 1. Analyze and chunk with Gemini
            val analysis = geminiClient.analyzeAndChunkNotes(notesText, mode)
                ?: throw Exception("Gemini returned invalid study mapping. Please verify your internet connection.")

            // Guess a title from Gemini's welcome or the first block, or use short topic
            val subjectType = analysis.subjectType ?: "General"
            val blocksList = analysis.blocks ?: emptyList()
            val titleText = if (blocksList.isNotEmpty()) {
                val block1 = blocksList.first()
                "Recall: ${block1.title ?: "Topic"}"
            } else {
                "Study Session"
            }

            // 2. Insert Session placeholder
            val sessionEntity = StudySessionEntity(
                title = titleText,
                subjectType = subjectType,
                pastedText = notesText,
                currentPhase = "REREAD", // Starts by reading the material
                brainDumpText = null,
                startedAt = System.currentTimeMillis(),
                sessionMode = mode
            )
            val sessionId = studyDao.insertSession(sessionEntity)

            // 3. Insert Study Blocks
            val blockEntities = blocksList.mapIndexed { idx, blk ->
                StudyBlockEntity(
                    sessionId = sessionId,
                    blockIndex = idx,
                    title = blk.title ?: "Block ${idx + 1}",
                    content = blk.content ?: "",
                    keyTermsRaw = (blk.keyTerms ?: emptyList()).filterNotNull().joinToString(";")
                )
            }
            studyDao.insertBlocks(blockEntities)

            // 4. Insert Block Questions
            val questionEntities = mutableListOf<StudyQuestionEntity>()
            blocksList.forEachIndexed { blockIdx, blk ->
                (blk.questions ?: emptyList()).forEach { q ->
                    val qText = q.questionText
                    val aText = q.idealAnswer
                    if (!qText.isNullOrBlank() && !aText.isNullOrBlank()) {
                        questionEntities.add(
                            StudyQuestionEntity(
                                sessionId = sessionId,
                                blockIndex = blockIdx,
                                questionText = qText,
                                idealAnswer = aText,
                                isIntegrative = false
                            )
                        )
                    }
                }
            }

            // 5. Insert Integrative Questions if any
            analysis.integrativeQuestions?.forEach { q ->
                val qText = q.questionText
                val aText = q.idealAnswer
                if (!qText.isNullOrBlank() && !aText.isNullOrBlank()) {
                    questionEntities.add(
                        StudyQuestionEntity(
                            sessionId = sessionId,
                            blockIndex = null, // null represents integrative
                            questionText = qText,
                            idealAnswer = aText,
                            isIntegrative = true
                        )
                    )
                }
            }

            studyDao.insertQuestions(questionEntities)
            sessionId
        } catch (e: Exception) {
            Log.e("StudyRepository", "Error compiling new active recall session", e)
            throw e
        }
    }

    suspend fun submitBrainDump(sessionId: Long, text: String): String = withContext(Dispatchers.IO) {
        val fullyLoaded = studyDao.getFullyPopulatedSession(sessionId) ?: return@withContext "Session not found."
        
        val feedback = geminiClient.evaluateBrainDump(fullyLoaded.session.pastedText, text)
        
        val updated = fullyLoaded.session.copy(
            brainDumpText = text,
            brainDumpFeedback = feedback,
            currentPhase = "BRAINDUMP_REVIEW"
        )
        studyDao.updateSession(updated)
        feedback
    }

    suspend fun startActiveRecallTest(sessionId: Long) = withContext(Dispatchers.IO) {
        val fullyLoaded = studyDao.getFullyPopulatedSession(sessionId) ?: return@withContext
        val updated = fullyLoaded.session.copy(
            currentPhase = "TESTING",
            currentBlockIndex = 0,
            currentQuestionIndex = 0
        )
        studyDao.updateSession(updated)
    }

    suspend fun skipBrainDump(sessionId: Long) = withContext(Dispatchers.IO) {
        val fullyLoaded = studyDao.getFullyPopulatedSession(sessionId) ?: return@withContext
        val updated = fullyLoaded.session.copy(
            currentPhase = "TESTING",
            currentBlockIndex = 0,
            currentQuestionIndex = 0
        )
        studyDao.updateSession(updated)
    }

    suspend fun evaluateQuestionAnswer(
        sessionId: Long,
        questionId: Long,
        studentAnswer: String
    ): AnswerEvaluationResponse? = withContext(Dispatchers.IO) {
        val fullyLoaded = studyDao.getFullyPopulatedSession(sessionId) ?: return@withContext null
        val question = fullyLoaded.questions.find { it.id == questionId } ?: return@withContext null

        // Get appropriate block content for context
        val blockContent = if (question.blockIndex != null) {
            fullyLoaded.blocks.find { it.blockIndex == question.blockIndex }?.content ?: ""
        } else {
            fullyLoaded.session.pastedText
        }

        val eval = geminiClient.evaluateAnswer(
            subjectType = fullyLoaded.session.subjectType,
            blockContent = blockContent,
            question = question.questionText,
            idealAnswer = question.idealAnswer,
            studentAnswer = studentAnswer
        ) ?: return@withContext null

        val isRetestVal = eval.correctness != "CORRECT"

        // Update question record
        studyDao.updateQuestionResponse(
            id = question.id,
            ans = studentAnswer,
            status = eval.correctness,
            feedback = eval.feedback,
            tips = eval.improvementTips,
            retest = isRetestVal
        )

        // Increment score of session if correct
        val freshlyLoaded = studyDao.getFullyPopulatedSession(sessionId)
        if (freshlyLoaded != null) {
            val totalQuestionsSubmitted = freshlyLoaded.questions.count { it.studentAnswer != null }
            val totalQuestionsCorrect = freshlyLoaded.questions.count { it.evaluationStatus == "CORRECT" }
            studyDao.updateSession(
                freshlyLoaded.session.copy(
                    activeRecallScore = totalQuestionsCorrect,
                    activeRecallTotal = totalQuestionsSubmitted
                )
            )
        }

        eval
    }

    suspend fun updateSessionPhase(sessionId: Long, nextPhase: String) = withContext(Dispatchers.IO) {
        val fullyLoaded = studyDao.getFullyPopulatedSession(sessionId) ?: return@withContext
        val updated = fullyLoaded.session.copy(currentPhase = nextPhase)
        studyDao.updateSession(updated)
    }

    suspend fun sendChatQuery(sessionId: Long, history: List<Map<String, String>>, message: String): String = withContext(Dispatchers.IO) {
        val session = studyDao.getFullyPopulatedSession(sessionId) ?: return@withContext "Error: Session context lost."
        geminiClient.chatSession(session.session.pastedText, history, message)
    }

    suspend fun advanceTestingIndices(
        sessionId: Long,
        nextBlockIdx: Int,
        nextQuestionIdx: Int
    ) = withContext(Dispatchers.IO) {
        val fullyLoaded = studyDao.getFullyPopulatedSession(sessionId) ?: return@withContext
        val updated = fullyLoaded.session.copy(
            currentBlockIndex = nextBlockIdx,
            currentQuestionIndex = nextQuestionIdx
        )
        studyDao.updateSession(updated)
    }

    suspend fun finishSession(sessionId: Long) = withContext(Dispatchers.IO) {
        val fullyLoaded = studyDao.getFullyPopulatedSession(sessionId) ?: return@withContext
        val totalCorrect = fullyLoaded.questions.count { it.evaluationStatus == "CORRECT" }
        val totalQuestions = fullyLoaded.questions.size
        val updated = fullyLoaded.session.copy(
            currentPhase = "COMPLETED",
            completedAt = System.currentTimeMillis(),
            activeRecallScore = totalCorrect,
            activeRecallTotal = totalQuestions
        )
        studyDao.updateSession(updated)
    }

    suspend fun updateQuestionDirect(question: StudyQuestionEntity) = withContext(Dispatchers.IO) {
        studyDao.updateQuestion(question)
    }

    suspend fun deleteSessionById(sessionId: Long) = withContext(Dispatchers.IO) {
        studyDao.deleteSession(sessionId)
    }

    suspend fun extractTextFromPdfImages(base64Jpegs: List<String>): String = withContext(Dispatchers.IO) {
        geminiClient.extractTextFromPdfImages(base64Jpegs)
    }
}
