package org.opensanum.domain.common

import java.util.UUID

@JvmInline
value class ConversationId(val value: String) {
    init {
        require(value.isNotBlank()) { "ConversationId must not be blank" }
    }

    companion object {
        fun random(): ConversationId = ConversationId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class MessageId(val value: String) {
    init {
        require(value.isNotBlank()) { "MessageId must not be blank" }
    }

    companion object {
        fun random(): MessageId = MessageId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class GenerationId(val value: String) {
    init {
        require(value.isNotBlank()) { "GenerationId must not be blank" }
    }

    companion object {
        fun random(): GenerationId = GenerationId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class DocumentId(val value: String) {
    init {
        require(value.isNotBlank()) { "DocumentId must not be blank" }
    }

    companion object {
        fun random(): DocumentId = DocumentId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class ObservationId(val value: String) {
    init {
        require(value.isNotBlank()) { "ObservationId must not be blank" }
    }

    companion object {
        fun random(): ObservationId = ObservationId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class MedicationId(val value: String) {
    init {
        require(value.isNotBlank()) { "MedicationId must not be blank" }
    }

    companion object {
        fun random(): MedicationId = MedicationId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class MemoryId(val value: String) {
    init {
        require(value.isNotBlank()) { "MemoryId must not be blank" }
    }

    companion object {
        fun random(): MemoryId = MemoryId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class ProposalId(val value: String) {
    init {
        require(value.isNotBlank()) { "ProposalId must not be blank" }
    }

    companion object {
        fun random(): ProposalId = ProposalId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class GrantId(val value: String) {
    init {
        require(value.isNotBlank()) { "GrantId must not be blank" }
    }

    companion object {
        fun random(): GrantId = GrantId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class AnatomicalNodeId(val value: String) {
    init {
        require(value.isNotBlank()) { "AnatomicalNodeId must not be blank" }
    }
}

@JvmInline
value class EpisodeId(val value: String) {
    init {
        require(value.isNotBlank()) { "EpisodeId must not be blank" }
    }

    companion object {
        fun random(): EpisodeId = EpisodeId(UUID.randomUUID().toString())
    }
}

@JvmInline
value class AnatomyLinkId(val value: String) {
    init {
        require(value.isNotBlank()) { "AnatomyLinkId must not be blank" }
    }

    companion object {
        fun random(): AnatomyLinkId = AnatomyLinkId(UUID.randomUUID().toString())
    }
}

interface Clock {
    fun nowMillis(): Long
}

object SystemClock : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}

enum class AppLocale(val tag: String?) {
    SYSTEM(null),
    CA("ca"),
    ES("es"),
    EN("en"),
    FR("fr"),
    DE("de"),
    IT("it"),
    PT("pt");

    companion object {
        fun fromTag(tag: String?): AppLocale =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) } ?: SYSTEM
    }
}

sealed interface AssistantLanguagePolicy {
    data object Auto : AssistantLanguagePolicy
    data object FollowUi : AssistantLanguagePolicy
    data class Fixed(val locale: AppLocale) : AssistantLanguagePolicy
}

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM,
}
