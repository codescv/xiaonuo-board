package dev.xiaonuoboard.app.writing

import kotlinx.serialization.Serializable

@Serializable
enum class WritingPackKind { ALPHABET, NUMBER, HANZI, CUSTOM }

@Serializable
enum class WritingGuideType { FOUR_LINE, TIAN_ZI, PLAIN }

enum class WritingIllustrationFormat(val storageKey: String) {
    VECTOR("vector"),
    PNG("png"),
    ;

    companion object {
        fun fromStorage(raw: String?): WritingIllustrationFormat =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: VECTOR
    }
}

/** One traceable card inside a [WritingPack] (e.g. `A / a · Apple`). */
@Serializable
data class WritingCard(
    val id: String,
    /** Primary / uppercase character shown on the card (e.g. `"A"`, `"1"`, `"水"`). */
    val upper: String,
    /** Optional secondary / lowercase character (e.g. `"a"`; empty for numbers / hanzi). */
    val lower: String = "",
    /** Vocabulary word starting with or containing the character (e.g. `"Apple"`). */
    val word: String = "",
    /** Friendly localized subtitle (e.g. `"苹果 · A is for Apple"`). */
    val subtitle: String = "",
    /** Relative path inside the pack for a vector `.svg` illustration, if bundled. */
    val svgAsset: String? = null,
    /** Relative path inside the pack for a raster `.png`/`.webp`/`.jpg` illustration, if bundled. */
    val pngAsset: String? = null,
    /** How many leading characters of [word] to highlight in accent red. */
    val highlightPrefixLen: Int = 1,
) {
    val hasLower: Boolean get() = lower.isNotBlank()
    val hasVector: Boolean get() = !svgAsset.isNullOrBlank()
    val hasPng: Boolean get() = !pngAsset.isNullOrBlank()
}

/** Serialized manifest (`pack.json`) of an extensible writing practice pack. */
@Serializable
data class WritingPackManifest(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val kind: WritingPackKind = WritingPackKind.ALPHABET,
    val guideType: WritingGuideType = WritingGuideType.FOUR_LINE,
    val version: Int = 1,
    val cards: List<WritingCard> = emptyList(),
)

/** Loaded writing pack, backed either by APK `assets/writing_packs/{id}` or `filesDir/writing_packs/{id}`. */
data class WritingPack(
    val manifest: WritingPackManifest,
    val builtIn: Boolean,
    /** Asset subdirectory (when [builtIn]) or absolute filesystem directory path (when external). */
    val rootPath: String,
) {
    val id: String get() = manifest.id
    val title: String get() = manifest.title
    val subtitle: String get() = manifest.subtitle
    val kind: WritingPackKind get() = manifest.kind
    val guideType: WritingGuideType get() = manifest.guideType
    val cards: List<WritingCard> get() = manifest.cards

    val supportsVector: Boolean get() = cards.any { it.hasVector }
    val supportsPng: Boolean get() = cards.any { it.hasPng }
    val supportsBothFormats: Boolean get() = supportsVector && supportsPng
}

/** Persisted per-card practice progress and auto-grade best score. */
@Serializable
data class WritingCardProgress(
    val packId: String,
    val cardId: String,
    val updatedAt: Long,
    val bestScore: Int? = null,
    val lastScore: Int? = null,
    val stars: Int = 0,
    val practiced: Boolean = true,
) {
    val key: String get() = progressKey(packId, cardId)

    companion object {
        fun progressKey(packId: String, cardId: String): String = "${packId}__${cardId}"
    }
}
