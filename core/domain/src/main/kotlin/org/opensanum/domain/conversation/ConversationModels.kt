package org.opensanum.domain.conversation

import org.opensanum.domain.common.ConversationId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.GenerationId
import org.opensanum.domain.common.MessageId
import org.opensanum.domain.inference.AttemptStatus
import org.opensanum.domain.inference.InferenceBackend
import org.opensanum.domain.safety.RiskLevel

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

data class CitationRef(
    val evidenceId: String,
    val documentId: DocumentId,
    val documentName: String,
    val pageNumber: Int,
    val excerpt: String,
    val verified: Boolean,
)

data class ToolTraceEntry(
    val toolName: String,
    val summary: String,
    val durationMs: Long,
    val succeeded: Boolean,
)

data class ChatMessage(
    val id: MessageId,
    val conversationId: ConversationId,
    val parentMessageId: MessageId?,
    val role: MessageRole,
    val text: String,
    val status: AttemptStatus,
    val riskLevel: RiskLevel = RiskLevel.NONE,
    val citations: List<CitationRef> = emptyList(),
    val toolTraces: List<ToolTraceEntry> = emptyList(),
    val attachmentDocumentIds: List<DocumentId> = emptyList(),
    val createdAt: Long,
)

data class Conversation(
    val id: ConversationId,
    val title: String,
    val memoryEnabled: Boolean = true,
    val activeLeafMessageId: MessageId? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

data class GenerationAttempt(
    val id: GenerationId,
    val conversationId: ConversationId,
    val assistantMessageId: MessageId,
    val triggeringMessageId: MessageId,
    val status: AttemptStatus,
    val lastSequence: Long,
    val backend: InferenceBackend? = null,
    val ttftMs: Long? = null,
    val decodeTps: Double? = null,
    val errorCode: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

interface ConversationRepository {
    suspend fun listConversations(): List<Conversation>
    suspend fun getConversation(id: ConversationId): Conversation?
    suspend fun createConversation(conversation: Conversation)
    suspend fun renameConversation(id: ConversationId, title: String, updatedAt: Long)
    suspend fun setMemoryEnabled(id: ConversationId, enabled: Boolean, updatedAt: Long)
    suspend fun setActiveLeaf(id: ConversationId, leafMessageId: MessageId?, updatedAt: Long)
    suspend fun deleteConversation(id: ConversationId)

    suspend fun getMessages(conversationId: ConversationId): List<ChatMessage>
    suspend fun getMessage(id: MessageId): ChatMessage?
    suspend fun insertTurnMessages(
        conversationId: ConversationId,
        userMessage: ChatMessage?,
        assistantPlaceholder: ChatMessage,
        attempt: GenerationAttempt,
    )
    suspend fun updateAssistantContent(
        messageId: MessageId,
        text: String,
        status: AttemptStatus,
        riskLevel: RiskLevel,
        citations: List<CitationRef>,
        toolTraces: List<ToolTraceEntry>,
        updatedAt: Long,
    )
    suspend fun updateAttempt(attempt: GenerationAttempt)
    suspend fun claimQueuedAttempt(attemptId: GenerationId, nowMillis: Long): Boolean
    suspend fun listNonTerminalAttempts(): List<GenerationAttempt>
    suspend fun searchMessages(query: String, limit: Int = 30): List<ChatMessage>
}
