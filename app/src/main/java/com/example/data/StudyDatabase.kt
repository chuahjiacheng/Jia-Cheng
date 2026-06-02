package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// --- Room Entities ---

@Entity(tableName = "study_sessions")
data class StudySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subjectType: String, // "Science", "History", or "General"
    val pastedText: String,
    val currentPhase: String, // "PASTE", "REREAD", "CHAT", "BRAINDUMP_OFFER", "BRAINDUMP_ACTIVE", "BRAINDUMP_REVIEW", "TESTING", "INTEGRATIVE", "RETEST", "COMPLETED"
    val brainDumpText: String? = null,
    val brainDumpFeedback: String? = null,
    val startedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val currentBlockIndex: Int = 0,
    val currentQuestionIndex: Int = 0,
    val activeRecallScore: Int = 0,
    val activeRecallTotal: Int = 0,
    val sessionMode: String = "MODERATE"
)

@Entity(
    tableName = "study_blocks",
    foreignKeys = [
        ForeignKey(
            entity = StudySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class StudyBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val blockIndex: Int,
    val title: String,
    val content: String,
    val keyTermsRaw: String // Semicolon separated
) {
    fun getKeyTerms(): List<String> {
        return if (keyTermsRaw.isBlank()) emptyList() else keyTermsRaw.split(";").map { it.trim() }
    }
}

@Entity(
    tableName = "study_questions",
    foreignKeys = [
        ForeignKey(
            entity = StudySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class StudyQuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val blockIndex: Int?, // null if integrative question
    val questionText: String,
    val idealAnswer: String,
    val studentAnswer: String? = null,
    val isIntegrative: Boolean = false,
    val isRetestCandidate: Boolean = false,
    val evaluationStatus: String = "UNANSWERED", // "UNANSWERED", "CORRECT", "PARTIAL", "INCORRECT", "UNSURE"
    val aiFeedback: String? = null,
    val aiTips: String? = null
)

// --- Relation Class for Fetching fully populated Sessions ---

data class FullyPopulatedSession(
    @Embedded val session: StudySessionEntity,
    @Relation(parentColumn = "id", entityColumn = "sessionId") val blocks: List<StudyBlockEntity>,
    @Relation(parentColumn = "id", entityColumn = "sessionId") val questions: List<StudyQuestionEntity>
)

// --- Data Access Objects (DAO) ---

@Dao
interface StudyDao {
    @Query("SELECT * FROM study_sessions ORDER BY startedAt DESC")
    fun getAllSessionsFlow(): Flow<List<StudySessionEntity>>

    @Transaction
    @Query("SELECT * FROM study_sessions WHERE id = :sessionId")
    fun getFullyPopulatedSessionFlow(sessionId: Long): Flow<FullyPopulatedSession?>

    @Transaction
    @Query("SELECT * FROM study_sessions WHERE id = :sessionId")
    suspend fun getFullyPopulatedSession(sessionId: Long): FullyPopulatedSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: StudySessionEntity): Long

    @Update
    suspend fun updateSession(session: StudySessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlocks(blocks: List<StudyBlockEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestions(questions: List<StudyQuestionEntity>)

    @Update
    suspend fun updateQuestion(question: StudyQuestionEntity)

    @Query("UPDATE study_questions SET studentAnswer = :ans, evaluationStatus = :status, aiFeedback = :feedback, aiTips = :tips, isRetestCandidate = :retest WHERE id = :id")
    suspend fun updateQuestionResponse(id: Long, ans: String, status: String, feedback: String, tips: String, retest: Boolean)

    @Query("DELETE FROM study_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)
}

// --- App Database Configuration ---

@Database(
    entities = [StudySessionEntity::class, StudyBlockEntity::class, StudyQuestionEntity::class],
    version = 2,
    exportSchema = false
)
abstract class StudyDatabase : RoomDatabase() {
    abstract fun studyDao(): StudyDao

    companion object {
        @Volatile
        private var INSTANCE: StudyDatabase? = null

        fun getDatabase(context: android.content.Context): StudyDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    StudyDatabase::class.java,
                    "study_recall_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
