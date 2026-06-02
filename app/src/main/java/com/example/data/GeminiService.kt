package com.example.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import com.squareup.moshi.FromJson
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit
import com.example.BuildConfig
import android.util.Log

// --- Retrofit & Moshi Core models for General Gemini API ---

data class GenerateContentRequest(
    @Json(name = "contents") val contents: List<Content>,
    @Json(name = "generationConfig") val generationConfig: GenerationConfig? = null,
    @Json(name = "systemInstruction") val systemInstruction: Content? = null
)

@JsonClass(generateAdapter = true)
data class Content(
    @Json(name = "parts") val parts: List<Part>
)

@JsonClass(generateAdapter = true)
data class Blob(
    @Json(name = "mimeType") val mimeType: String,
    @Json(name = "data") val data: String
)

data class Part(
    @Json(name = "text") val text: String? = null,
    @Json(name = "inlineData") val inlineData: Blob? = null
)

data class GenerationConfig(
    @Json(name = "responseMimeType") val responseMimeType: String? = null,
    @Json(name = "temperature") val temperature: Float? = null
)

@JsonClass(generateAdapter = true)
data class GenerateContentResponse(
    @Json(name = "candidates") val candidates: List<Candidate>?
)

@JsonClass(generateAdapter = true)
data class Candidate(
    @Json(name = "content") val content: Content?
)

// --- Specific Study Assistant Structs ---

@JsonClass(generateAdapter = true)
data class QuestionAna(
    @Json(name = "questionText") val questionText: String? = null,
    @Json(name = "idealAnswer") val idealAnswer: String? = null
)

@JsonClass(generateAdapter = true)
data class NotesBlockAna(
    @Json(name = "title") val title: String? = null,
    @Json(name = "content") val content: String? = null,
    @Json(name = "keyTerms") val keyTerms: List<String>? = null,
    @Json(name = "questions") val questions: List<QuestionAna>? = null
)

@JsonClass(generateAdapter = true)
data class NotesAnalysisResponse(
    @Json(name = "subjectType") val subjectType: String? = null, // "Science", "History", or "General"
    @Json(name = "scaffoldIntroduction") val scaffoldIntroduction: String? = null,
    @Json(name = "blocks") val blocks: List<NotesBlockAna>? = null,
    @Json(name = "integrativeQuestions") val integrativeQuestions: List<QuestionAna>? = null
)

@JsonClass(generateAdapter = true)
data class AnswerEvaluationResponse(
    @Json(name = "correctness") val correctness: String, // "CORRECT", "PARTIAL", "INCORRECT", "UNSURE"
    @Json(name = "wasUnsure") val wasUnsure: Boolean,
    @Json(name = "feedback") val feedback: String,
    @Json(name = "improvementTips") val improvementTips: String,
    @Json(name = "idealExplanation") val idealExplanation: String
)

// --- Retrofit Service Interface ---

interface GeminiApiService {
    @POST("v1beta/models/gemini-3.5-flash:generateContent")
    suspend fun generateContent(
        @Query("key") apiKey: String,
        @Body request: GenerateContentRequest
    ): GenerateContentResponse
}

class PartAdapter {
    @ToJson
    fun toJson(writer: com.squareup.moshi.JsonWriter, value: Part) {
        writer.beginObject()
        if (value.text != null) {
            writer.name("text").value(value.text)
        }
        if (value.inlineData != null) {
            writer.name("inlineData")
            writer.beginObject()
            writer.name("mimeType").value(value.inlineData.mimeType)
            writer.name("data").value(value.inlineData.data)
            writer.endObject()
        }
        writer.endObject()
    }

    @FromJson
    fun fromJson(reader: com.squareup.moshi.JsonReader): Part {
        var text: String? = null
        var inlineData: Blob? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "text" -> text = reader.nextString()
                "inlineData" -> {
                    var mimeType = ""
                    var data = ""
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "mimeType" -> mimeType = reader.nextString()
                            "data" -> data = reader.nextString()
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                    inlineData = Blob(mimeType, data)
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return Part(text, inlineData)
    }
}

class GenerationConfigAdapter {
    @ToJson
    fun toJson(writer: com.squareup.moshi.JsonWriter, value: GenerationConfig) {
        writer.beginObject()
        if (value.responseMimeType != null) {
            writer.name("responseMimeType").value(value.responseMimeType)
        }
        if (value.temperature != null) {
            writer.name("temperature").value(value.temperature)
        }
        writer.endObject()
    }

    @FromJson
    fun fromJson(reader: com.squareup.moshi.JsonReader): GenerationConfig {
        var responseMimeType: String? = null
        var temperature: Float? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "responseMimeType" -> responseMimeType = reader.nextString()
                "temperature" -> temperature = reader.nextDouble().toFloat()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return GenerationConfig(responseMimeType, temperature)
    }
}

class GenerateContentRequestAdapter {
    @ToJson
    fun toJson(
        writer: com.squareup.moshi.JsonWriter,
        value: GenerateContentRequest,
        contentAdapter: com.squareup.moshi.JsonAdapter<Content>,
        configAdapter: com.squareup.moshi.JsonAdapter<GenerationConfig>
    ) {
        writer.beginObject()
        writer.name("contents")
        writer.beginArray()
        value.contents.forEach { contentAdapter.toJson(writer, it) }
        writer.endArray()
        if (value.generationConfig != null) {
            writer.name("generationConfig")
            configAdapter.toJson(writer, value.generationConfig)
        }
        if (value.systemInstruction != null) {
            writer.name("systemInstruction")
            contentAdapter.toJson(writer, value.systemInstruction)
        }
        writer.endObject()
    }

    @FromJson
    fun fromJson(
        reader: com.squareup.moshi.JsonReader,
        contentAdapter: com.squareup.moshi.JsonAdapter<Content>,
        configAdapter: com.squareup.moshi.JsonAdapter<GenerationConfig>
    ): GenerateContentRequest {
        var contents: List<Content>? = null
        var generationConfig: GenerationConfig? = null
        var systemInstruction: Content? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "contents" -> {
                    val list = mutableListOf<Content>()
                    reader.beginArray()
                    while (reader.hasNext()) {
                        contentAdapter.fromJson(reader)?.let { list.add(it) }
                    }
                    reader.endArray()
                    contents = list
                }
                "generationConfig" -> generationConfig = configAdapter.fromJson(reader)
                "systemInstruction" -> systemInstruction = contentAdapter.fromJson(reader)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return GenerateContentRequest(contents ?: emptyList(), generationConfig, systemInstruction)
    }
}

class RetryInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        var response: Response? = null
        var tryCount = 0
        val maxRetries = 4
        var delayMs = 1500L
        
        while (tryCount <= maxRetries) {
            tryCount++
            try {
                response?.close()
                response = chain.proceed(request)
                if (response.isSuccessful) {
                    return response
                }
                
                val code = response.code
                if (code == 503 || code == 429 || code == 504 || code == 502) {
                    if (tryCount <= maxRetries) {
                        Log.w("RetryInterceptor", "Temporary HTTP $code error (effort $tryCount/$maxRetries). Retrying in ${delayMs}ms...")
                        Thread.sleep(delayMs)
                        delayMs *= 2
                        continue
                    }
                }
                return response
            } catch (e: Exception) {
                if (e is IOException || e is java.net.SocketTimeoutException) {
                    if (tryCount <= maxRetries) {
                        Log.w("RetryInterceptor", "Network error: ${e.message} (effort $tryCount/$maxRetries). Retrying in ${delayMs}ms...")
                        Thread.sleep(delayMs)
                        delayMs *= 2
                        continue
                    }
                }
                throw e
            }
        }
        return response ?: throw IOException("Max retries exceeded with empty response")
    }
}

object RetrofitClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/"

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(RetryInterceptor())
        .build()

    val moshi: Moshi = Moshi.Builder()
        .add(PartAdapter())
        .add(GenerationConfigAdapter())
        .add(GenerateContentRequestAdapter())
        .add(KotlinJsonAdapterFactory())
        .build()

    val service: GeminiApiService by lazy {
        val retrofit = Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
        retrofit.create(GeminiApiService::class.java)
    }
}

@JsonClass(generateAdapter = true)
data class AnswerEvaluationResponseRaw(
    @Json(name = "correctness") val correctness: String? = null,
    @Json(name = "wasUnsure") val wasUnsure: Boolean? = null,
    @Json(name = "feedback") val feedback: String? = null,
    @Json(name = "improvementTips") val improvementTips: String? = null,
    @Json(name = "idealExplanation") val idealExplanation: String? = null
)

private fun extractJson(text: String): String {
    val clean = text.trim()
    val firstBrace = clean.indexOf("{")
    val firstBracket = clean.indexOf("[")
    val lastBrace = clean.lastIndexOf("}")
    val lastBracket = clean.lastIndexOf("]")
    
    val start = if (firstBrace != -1 && firstBracket != -1) {
        minOf(firstBrace, firstBracket)
    } else if (firstBrace != -1) {
        firstBrace
    } else {
        firstBracket
    }
    
    val end = if (lastBrace != -1 && lastBracket != -1) {
        maxOf(lastBrace, lastBracket)
    } else if (lastBrace != -1) {
        lastBrace
    } else {
        lastBracket
    }
    
    return if (start != -1 && end != -1 && end > start) {
        clean.substring(start, end + 1)
    } else {
        clean
    }
}

class GeminiClient {

    private val apiKey: String
        get() = BuildConfig.GEMINI_API_KEY

    /**
     * Chunk the incoming user notes into logical sections, detect the subject,
     * compose Cambridge/IGCSE-style questions, and provide an initial introduction.
     */
    suspend fun analyzeAndChunkNotes(notes: String, mode: String): NotesAnalysisResponse? {
        val modeInstruction = when (mode.uppercase()) {
            "EXHAUSTIVE" -> """
                You MUST run an EXHAUSTIVE study analysis. Double down on thoroughness:
                - Divide the notes into 3 to 4 detailed blocks.
                - Do not miss ANY minor points, facts, figures, secondary names, dates, or specifications, even if they aren't highly important.
                - Create 3 detailed review questions per block plus 2 complex integrative linkage questions.
                - The student wants to check themselves on every single detail!
            """.trimIndent()
            "SPEEDRUN" -> """
                You MUST run a SPEEDRUN study analysis. Double down on brevity:
                - Divide the notes into only 1 to 2 broad high-level blocks.
                - Focus strictly and exclusively on the highest-priority, main core points of the material. Skip unimportant details.
                - Create only 1 key exam-style question per block plus 1 simple integrative linkage question.
                - Make the entire session fast, streamlined, and direct.
            """.trimIndent()
            else -> """
                You MUST run a MODERATE study analysis. Strike a balance:
                - Divide the notes into 2 to 3 logical blocks.
                - Emphasize the primary main points, but alongside include a few minor details or potential blind spots being tested.
                - Create exactly 2 clear exam-style questions per block plus 1 to 2 integrative linkage questions.
                - This is the standard balanced approach for standard Year 8 exam preparation.
            """.trimIndent()
        }

        val prompt = """
            Deconstruct and organize the following study material provided by a Year 8 student in Malaysia.
            Follow these instructions closely:
            1. Determine whether the material is mostly Science, History, or General.
            2. Split the notes into logical, sequential "blocks" (chunks) according to the session mode instructions below.
            
            Session Mode Configuration:
            $modeInstruction

            3. For each block:
               - Give a distinct, topic-focused title.
               - Extract the exact or closely summarized content that forms this sub-topic.
               - Identify 3-5 key terms or key dates.
               - Compose the correct amount of self-test questions per the mode configuration.
                 * If the subject is Science, write questions in Cambridge Lower Secondary/IGCSE Exam Style: clear, precise, asking for definitions, functions, explanations, and with zero references to solutions or hints.
                 * If the subject is History, write questions focused on dates, causation, and significance.
                 * Provide the ideal sample answer for each question based ONLY on the text.
            4. Provide the correct amount of "integrative big-link" questions connecting blocks together as per the session mode. Provide ideal sample answers for them.
            5. Provide a friendly Malaysian Year 8 styled intro (e.g., using welcoming local encouragement, mentioning "StudyLock" or "Year 8 success" warmly).

            Return a valid JSON object matching the following structure exactly, with no additional markdown formatting outside of JSON, and escape strings correctly:
            {
              "subjectType": "Science", // Options: "Science", "History", or "General"
              "scaffoldIntroduction": "A friendly welcome message mentioning 'StudyLock'...",
              "blocks": [
                {
                  "title": "Block Title",
                  "content": "The specific subset text of this block...",
                  "keyTerms": ["term1", "term2"],
                  "questions": [
                    {
                      "questionText": "Science Exam-style or History causation-focused question",
                      "idealAnswer": "Perfect expected response based ONLY on notes"
                    }
                  ]
                }
              ],
              "integrativeQuestions": [
                {
                  "questionText": "Big link connection question between blocks",
                  "idealAnswer": "Perfect expected response based on the entire notes"
                }
              ]
            }

            Source material to analyze:
            $notes
        """.trimIndent()

        val request = GenerateContentRequest(
            contents = listOf(Content(parts = listOf(Part(text = prompt)))),
            generationConfig = GenerationConfig(
                responseMimeType = "application/json",
                temperature = 0.2f
            ),
            systemInstruction = Content(parts = listOf(Part(text = "You are a friendly, expert Cambridge IGCSE and Lower Secondary Study Assistant tutor in Malaysia. You specialize in active recall pedagogies. Return valid JSON only.")))
        )

        val apiKey = this.apiKey
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY" || apiKey == "GEMINI_API_KEY" || apiKey == "YOUR_GEMINI_API_KEY") {
            throw Exception("Gemini API key is not configured. Please use the Secrets panel on the left side of AI Studio to add your GEMINI_API_KEY so the active recall study assistant can analyze your materials.")
        }

        return try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            val jsonText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
            if (jsonText != null) {
                Log.d("GeminiClient", "Analysis Response: $jsonText")
                val clean = extractJson(jsonText)
                try {
                    RetrofitClient.moshi.adapter(NotesAnalysisResponse::class.java).fromJson(clean)
                } catch (pe: Exception) {
                    Log.e("GeminiClient", "Failed to parse JSON response: $clean", pe)
                    throw Exception("Failed to parse the study plan from Gemini because of a bad JSON structure. Details: ${pe.localizedMessage}", pe)
                }
            } else {
                throw Exception("Received an empty response from Gemini. Please try again.")
            }
        } catch (e: Exception) {
            Log.e("GeminiClient", "Error analyzing notes", e)
            throw e
        }
    }

    /**
     * Perform general chats during the initiation stage where students might ask questions before active recall begins.
     */
    suspend fun chatSession(notes: String, chatHistory: List<Map<String, String>>, message: String): String {
        val systemPrompt = """
            You are a study assistant running an active recall helper session for a Year 8 IGCSE student in Malaysia.
            Your current task is to answer their clarifying questions about the material they just pasted, strictly based on the source material.
            Do not go outside of the source. If they ask about something not present, politely say that it isn't in their current notes and steer them back.
            Keep your responses helpful, encouraging, short, and suited for a 13-year-old student.

            Source Notes pasted by student:
            $notes
        """.trimIndent()

        val requestContents = mutableListOf<Content>()
        chatHistory.forEach { turn ->
            val role = turn["role"] ?: "user"
            val text = turn["text"] ?: ""
            // Map "assistant" to "model" for Gemini
            val geminiRole = if (role == "assistant") "model" else "user"
            // Note: Since standard REST Gemini expects model/user contents structure, we can formulate it or just pass as text list.
            requestContents.add(Content(parts = listOf(Part(text = "$geminiRole: $text"))))
        }
        // Add latest prompt
        requestContents.add(Content(parts = listOf(Part(text = "user: $message"))))

        val request = GenerateContentRequest(
            contents = requestContents,
            generationConfig = GenerationConfig(temperature = 0.4f),
            systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
        )

        return try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: "Sorry, I had trouble processing that question. Let's start the Active Recall test instead!"
        } catch (e: Exception) {
            Log.e("GeminiClient", "Error chatting", e)
            "Error communicating with assistant: ${e.message}"
        }
    }

    /**
     * Evaluate the student's answer against the ideal answer and block context.
     */
    suspend fun evaluateAnswer(
        subjectType: String,
        blockContent: String,
        question: String,
        idealAnswer: String,
        studentAnswer: String
    ): AnswerEvaluationResponse? {
        val studentLow = studentAnswer.trim().lowercase()
        val indicatesUnsure = studentLow.contains("don't know") || 
                             studentLow.contains("dont know") || 
                             studentLow.contains("dunno") || 
                             studentLow.contains("unsure") || 
                             studentLow.contains("not sure") ||
                             studentAnswer.trim() == "?" ||
                             studentAnswer.trim().length < 2

        val prompt = """
            Evaluate the following student response for a Year 8 IGCSE Active Recall session.
            
            Subject Type: ${subjectType}
            Question Asked: ${question}
            Ideal Expected Answer: ${idealAnswer}
            Student's Response: ${studentAnswer}
            
            Is student's response correct based on the ideal answer?
            Set correctness status to one of:
              - "CORRECT" if they accurately capture the core substance of the ideal answer, even with minor spelling choices.
              - "PARTIAL" if they got some facts/keywords correct but missed crucial components of the explanation.
              - "INCORRECT" if they answered incorrectly or made substantial errors.
              - "UNSURE" if they explicitly indicated they don't know, are unsure, or if indicatesUnsure was $indicatesUnsure. All vague, blank, or empty responses must also be marked "UNSURE" or "INCORRECT".

            If the correctness is "PARTIAL", "INCORRECT", or "UNSURE" (especially if unsure):
              - We must tell them to reread ONLY the relevant part of the notes.
              - Create a friendly feedback section.
              - Highlight what they missed without giving them direct test-solving hacks.
              - Adapt tone to Year 8 Malaysian student prep context.
              
            Return a valid JSON object matching this structure exactly (with no markdown outside, properly escaped):
            {
              "correctness": "CORRECT", // Must be "CORRECT", "PARTIAL", "INCORRECT", or "UNSURE"
              "wasUnsure": ${if (indicatesUnsure) "true" else "false"},
              "feedback": "Warm, constructive feedback about what was right/wrong...",
              "improvementTips": "Clear exam guidance tip (e.g. definitions or causations tips suitable for Year 8 IGCSE)...",
              "idealExplanation": "Brief, perfect explanation of the correct fact as listed in the notes."
            }
            
            Relevant block notes for reference:
            $blockContent
        """.trimIndent()

        val request = GenerateContentRequest(
            contents = listOf(Content(parts = listOf(Part(text = prompt)))),
            generationConfig = GenerationConfig(
                responseMimeType = "application/json",
                temperature = 0.3f
            ),
            systemInstruction = Content(parts = listOf(Part(text = "You are a professional examiner assessing a Year 8 student's active recall answer. Return valid JSON only. Do not give away unrelated knowledge. Rely purely on notes.")))
        )

        return try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            val jsonText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
            if (jsonText != null) {
                Log.d("GeminiClient", "Evaluation Response: $jsonText")
                val clean = extractJson(jsonText)
                val raw = RetrofitClient.moshi.adapter(AnswerEvaluationResponseRaw::class.java).fromJson(clean)
                if (raw != null) {
                    AnswerEvaluationResponse(
                        correctness = raw.correctness ?: "UNSURE",
                        wasUnsure = raw.wasUnsure ?: false,
                        feedback = raw.feedback ?: "Thank you of your explanation.",
                        improvementTips = raw.improvementTips ?: "",
                        idealExplanation = raw.idealExplanation ?: ""
                    )
                } else {
                    throw IllegalStateException("Invalid, empty evaluation response received from client.")
                }
            } else {
                throw IllegalStateException("No evaluation received from study assistant.")
            }
        } catch (e: Exception) {
            Log.e("GeminiClient", "Error evaluating answer", e)
            throw e
        }
    }

    /**
     * Evaluate the student's 10-minute brain dump at the start.
     */
    suspend fun evaluateBrainDump(notes: String, brainDump: String): String {
        val prompt = """
            The student just performed a "Brain Dump" as a warm-up exercise. Underneath is their source notes and their typed brain dump written from memory.
            Your job is to compare them:
            1. Cheerfully highlight what details they successfully recalled (dates, processes, key science concepts, etc.).
            2. Kindly list what major concepts/topics they haven't mentioned in their dump, which will be the focus target of today's active recall session.
            3. Do not formulate full questions yet; just give an inspiring brief comparison (200 words max) written in Malaysian Year 8 teacher style.
            
            Source Notes:
            $notes
            
            Student's Brain Dump:
            $brainDump
        """.trimIndent()

        val request = GenerateContentRequest(
            contents = listOf(Content(parts = listOf(Part(text = prompt)))),
            generationConfig = GenerationConfig(temperature = 0.5f),
            systemInstruction = Content(parts = listOf(Part(text = "You are an encouraging Year 8 IGCSE teacher in Malaysia evaluating a brain dump warm-up activity. Be warm, supportive, and structured.")))
        )

        return try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: "Good attempt at your entry dump! Let's get straight into testing to patch the spots."
        } catch (e: Exception) {
            Log.e("GeminiClient", "Error evaluating brain dump", e)
            "Wow! Nice work getting your brain dump down. Let's move on to the active recall testing rounds to consolidate everything!"
        }
    }

    /**
     * Extracts text from visual pages of PDFs using Gemini 3.5 Flash Model's multimodal capabilities.
     * We send base64 encoded JPEGs and instructions to transcribe text/notes.
     */
    suspend fun extractTextFromPdfImages(base64Jpegs: List<String>): String {
        if (base64Jpegs.isEmpty()) return ""
        
        val parts = mutableListOf<Part>()
        parts.add(Part(text = "Please examine each of the uploaded page images of a study document carefully. Transcribe all readable text, titles, descriptions, formulas, charts, notes, and study information into a comprehensive, neatly structured text set. Ignore unrelated margins, background clutter, or page numbers. Optimize the extracted text layout so it is perfect for active recall studying. Combine all pages in chronological order."))
        
        base64Jpegs.forEach { base64 ->
            parts.add(Part(inlineData = Blob(mimeType = "image/jpeg", data = base64)))
        }

        val request = GenerateContentRequest(
            contents = listOf(Content(parts = parts)),
            generationConfig = GenerationConfig(
                temperature = 0.2f
            ),
            systemInstruction = Content(parts = listOf(Part(text = "You are a professional material scanner. Your main task is to transcribe all textual content in the images accurately with neat Markdown headings structures, preserving structural content.")))
        )

        return try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: ""
        } catch (e: Exception) {
            Log.e("GeminiClient", "Error performing Multimodal OCR on PDF pages", e)
            ""
        }
    }
}
