package dev.xiaonuoboard.app.ai

import dev.xiaonuoboard.app.data.RefCharacter
import dev.xiaonuoboard.app.i18n.AppI18n
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Parsed result of a speech/text understanding call before sending the scene to image generation. */
data class InterpretedPrompt(
    val transcript: String,
    val title: String,
    val subject: String,
    val characterIds: List<String>,
) {
    val isEmpty: Boolean get() = subject.isBlank()
}

/**
 * Turns a child's spoken audio and/or typed description into a structured English coloring-page
 * subject referencing user-imported characters via `{C1}`..`{Cn}` placeholders.
 */
object PromptInterpreter {
    const val MAX_CHARACTERS = 4
    const val MAX_TITLE_CHARS = 16

    private val json = Json { ignoreUnknownKeys = true }

    fun instruction(
        characters: List<RefCharacter>,
        selectedIds: List<String>,
        typedText: String,
    ): String = buildString {
        appendLine("You turn a request for a children's coloring page into structured JSON for an illustrator.")
        appendLine("The request may be in Chinese, English or Japanese and may come from a small child.")
        appendLine("Return ONLY a single JSON object with keys: transcript, title, subject, character_ids.")
        appendLine("- transcript: the request exactly as said or typed, in its original language (\"\" if nothing intelligible).")
        appendLine("- title: a short, friendly, kid-safe title in the request's language (at most $MAX_TITLE_CHARS characters).")
        appendLine("- character_ids: array of library ids of the characters that appear in the picture (at most $MAX_CHARACTERS ids, no duplicates).")
        appendLine("  Include every library character the request mentions by name; accept nicknames, translations between")
        appendLine("  Chinese, English and Japanese, and near-homophones of the library names. Use only ids from the library below.")
        appendLine("  Always include every id listed under Pre-selected character ids when it exists in the library.")
        appendLine("- subject: one or two English sentences that describe the picture for the illustrator.")
        appendLine("  Refer to each character in character_ids ONLY by its placeholder: {C1} for the first id, {C2} for the second, and so on.")
        appendLine("  The library names are private labels the illustrator does not know: never write them, or any other")
        appendLine("  copyrighted character or brand name, in subject. Describe everything else in plain words.")
        appendLine("  When 2 or more characters appear, describe them clearly as separate individuals side by side with distinct positions or actions so the illustrator never merges them.")
        appendLine("  Use \"\" if the request is empty or unintelligible.")
        appendLine()
        appendLine("Available characters (id: name):")
        if (characters.isEmpty()) {
            appendLine("(none)")
        } else {
            for (c in characters) {
                appendLine("- ${c.id}: ${c.name}")
            }
        }
        if (selectedIds.isNotEmpty()) {
            appendLine()
            appendLine("Pre-selected character ids: ${selectedIds.joinToString(", ")}")
        }
        appendLine()
        if (typedText.isNotBlank()) {
            appendLine("Typed request: ${typedText.trim()}")
            appendLine("If audio is also attached, transcribe it and combine it with the typed request.")
        } else {
            appendLine("No typed text was provided. Transcribe the attached audio carefully in the speaker's language.")
        }
    }

    /**
     * Parses the model's JSON reply (tolerating markdown code fences and surrounding prose).
     * Preserves model character order, drops unknown IDs, caps at [MAX_CHARACTERS], and appends
     * any missing pre-selected IDs (within the cap) with `" Also include {Cn}."`.
     */
    fun parse(
        reply: String,
        characters: List<RefCharacter>,
        selectedIds: List<String>,
    ): InterpretedPrompt {
        val s = AppI18n.strings()
        val obj = extractJsonObject(reply) ?: throw GeminiException(s.geminiParseFailed)

        val knownIds = characters.map { it.id }.toSet()
        val orderedIds = ArrayList<String>()
        val rawIds = (obj["character_ids"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull?.trim() }
            .orEmpty()
        for (id in rawIds) {
            if (id in knownIds && id !in orderedIds && orderedIds.size < MAX_CHARACTERS) {
                orderedIds += id
            }
        }

        val missingPlaceholders = ArrayList<String>()
        for (sid in selectedIds) {
            if (sid in knownIds && sid !in orderedIds && orderedIds.size < MAX_CHARACTERS) {
                orderedIds += sid
                missingPlaceholders += "{C${orderedIds.size}}"
            }
        }

        val transcript = (obj["transcript"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val title = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().take(MAX_TITLE_CHARS)
        val rawSubject = (obj["subject"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val subject = if (rawSubject.isNotEmpty() && missingPlaceholders.isNotEmpty()) {
            buildString {
                append(rawSubject)
                for (ph in missingPlaceholders) {
                    append(" Also include ")
                    append(ph)
                    append('.')
                }
            }
        } else {
            rawSubject
        }
        return InterpretedPrompt(transcript = transcript, title = title, subject = subject, characterIds = orderedIds)
    }

    /** Replaces `{C1}`..`{C[characterCount]}` with explicit reference-image phrases for the image model. */
    fun expandSubject(subject: String, characterCount: Int): String {
        var out = subject
        for (i in 1..characterCount) {
            out = out.replace("{C$i}", "the character shown in reference image $i")
        }
        return out
    }

    /**
     * Stand-in for [interpret] when the understanding model cannot be used (or there is nothing to
     * interpret but the selected characters): the typed text becomes the subject as is.
     */
    fun fallback(typedText: String, characters: List<RefCharacter>, selectedIds: List<String>): InterpretedPrompt {
        val known = characters.associateBy { it.id }
        val ids = selectedIds.filter { it in known }.distinct().take(MAX_CHARACTERS)
        val text = typedText.trim()
        val placeholders = ids.indices.joinToString(" and ") { "{C${it + 1}}" }
        val subject = when {
            text.isNotEmpty() && ids.isEmpty() -> text
            text.isNotEmpty() -> "$text Include $placeholders."
            ids.isNotEmpty() -> "$placeholders smiling and waving hello" + if (ids.size > 1) " together." else "."
            else -> ""
        }
        val title = text.ifEmpty { ids.mapNotNull { known[it]?.name }.joinToString(" ") }.take(MAX_TITLE_CHARS)
        return InterpretedPrompt(transcript = text, title = title, subject = subject, characterIds = ids)
    }

    /** Synchronous understanding call; run on a background dispatcher. */
    fun interpret(
        client: GeminiImageClient,
        model: String,
        characters: List<RefCharacter>,
        selectedIds: List<String> = emptyList(),
        typedText: String = "",
        audio: InlineImage? = null,
    ): InterpretedPrompt {
        val prompt = instruction(characters, selectedIds, typedText)
        val inline = listOfNotNull(audio)
        val reply = client.generateText(model = model, prompt = prompt, inline = inline, jsonOutput = true)
        return parse(reply, characters, selectedIds)
    }

    private fun extractJsonObject(reply: String): JsonObject? {
        val trimmed = reply.trim()
        runCatching { json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()?.let { return it }
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { json.parseToJsonElement(trimmed.substring(start, end + 1)) as? JsonObject }.getOrNull()
    }
}
