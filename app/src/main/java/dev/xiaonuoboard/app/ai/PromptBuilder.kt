package dev.xiaonuoboard.app.ai

import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppStrings

/**
 * Prompt templates for the AI Magic Studio 3-step pipeline.
 * Subjects are described as ORIGINAL characters/themes (no third-party character likenesses).
 *
 * IMPORTANT: All model prompt strings (`Chip.english`, `Difficulty.spec`, `LINE_RULES`,
 * `COLORIZE`, `ALPHABET_OBJECTS`) MUST remain English for consistent image generation.
 */
object PromptBuilder {

    enum class Difficulty(val spec: String) {
        EASY("very thick bold black outlines (about 10px at 1200x1600), 10 to 18 large closed regions, no background clutter, plain white background"),
        STANDARD("clear bold black outlines (about 6px at 1200x1600), 20 to 40 closed regions, a cute sidekick and a simple background"),
        ;

        fun label(strings: AppStrings = AppI18n.strings()): String = strings.promptDifficultyLabel(this)
    }

    data class Chip(val id: String, val english: String) {
        fun label(strings: AppStrings = AppI18n.strings()): String =
            strings.promptCharacters[id] ?: strings.promptScenes[id] ?: id
    }

    val CHARACTERS = listOf(
        Chip("winter_princess", "an original cute winter princess with a snowflake dress"),
        Chip("puppy", "an original cheerful cartoon puppy"),
        Chip("piglet", "an original happy cartoon piglet in rain boots"),
        Chip("bread_hero", "an original friendly bakery hero made of bread loaves"),
        Chip("dinosaur", "an original cute baby dinosaur"),
        Chip("kitten", "an original cute kitten"),
    )

    val SCENES = listOf(
        Chip("snowman", "building a snowman in the snow"),
        Chip("sandcastle", "building a sandcastle at the beach"),
        Chip("birthday_cake", "with a big birthday cake"),
        Chip("hot_air_balloon", "riding a hot air balloon under a rainbow"),
        Chip("space_rocket", "flying a little rocket in space"),
        Chip("garden_picnic", "having a picnic in a flower garden"),
    )

    private const val LINE_RULES =
        "Black and white children's coloring book page, portrait 3:4. Pure black lines on pure white, " +
            "NO gray, NO shading, NO hatching, NO filled black areas, NO text. Every shape must be a fully " +
            "closed contour with no gaps so it can be paint-bucket filled."

    fun combo(character: Chip, scene: Chip, difficulty: Difficulty): String =
        "$LINE_RULES Subject: ${character.english}, ${scene.english}. Style: ${difficulty.spec}."

    fun alphabet(letter: Char, objectWord: String, difficulty: Difficulty = Difficulty.EASY): String {
        val up = letter.uppercaseChar()
        val low = letter.lowercaseChar()
        return "$LINE_RULES Subject: a big bold hollow bubble-letter uppercase '$up' and lowercase '$low' side by side, " +
            "with a cute $objectWord next to them. Style: ${difficulty.spec}."
    }

    fun freeText(description: String, difficulty: Difficulty): String =
        "$LINE_RULES Subject: ${description.trim()}. Style: ${difficulty.spec}."

    fun photoToLineArt(difficulty: Difficulty): String =
        "$LINE_RULES Convert the attached photo into a cute simplified cartoon coloring page that keeps the main " +
            "subject recognizable. Style: ${difficulty.spec}."

    private fun complexity(difficulty: Difficulty): String = when (difficulty) {
        Difficulty.EASY ->
            "ULTRA-SIMPLE TODDLER COLORING BOOK PAGE (ages 3-5, designed for a 7-inch tablet): " +
                "extra-thick bold smooth black outlines, ONLY 12 to 24 LARGE open closed shapes, " +
                "ONE huge zoomed-in foreground character filling 75% of the page, PLAIN SOLID WHITE BACKGROUND, " +
                "ZERO grass blades, ZERO small flowers, ZERO tiny stars, ZERO complex patterns or small details."
        Difficulty.STANDARD ->
            "SIMPLE CHUNKY KIDS COLORING BOOK PAGE (ages 4-6, designed for a 7-inch tablet): " +
                "thick bold smooth black outlines, ONLY 20 to 40 LARGE open closed shapes, " +
                "BIG zoomed-in foreground character(s) filling 75% of the page with at most 1-2 simple large props, " +
                "PLAIN CLEAN WHITE BACKGROUND, ZERO cluttered scenery, ZERO tiny leaves, ZERO grass tufts, " +
                "ZERO checkered patterns, ZERO small details."
    }

    /** Reference-aware line-art prompt; the request carries [referenceCount] character pictures first, in order. */
    fun scene(subject: String, referenceCount: Int, difficulty: Difficulty): String {
        val refClause = if (referenceCount <= 0) {
            ""
        } else {
            val which = if (referenceCount == 1) {
                "The attached image is a character reference (reference image 1). "
            } else {
                "The $referenceCount attached images are character references, numbered reference image 1 to $referenceCount in the order they are attached. "
            }
            which + "Match the character design, face, hair/ears, and outfit of the character(s) in the attached reference image(s), " +
                "simplified into big bold toddler-coloring-book shapes. "
        }
        return "Create a black-and-white toddler coloring book page (3:4 vertical portrait). $refClause" +
            "Subject: ${subject.trim()} ${complexity(difficulty)} " +
            "CRITICAL RULES: Pure black thick outlines (#000000) on a pure solid white background (#FFFFFF). " +
            "NO gray tones, NO shading, NO cross-hatching, NO gradients, NO color, NO text, NO watermarks, NO border frame. " +
            "Every shape must be a fully closed contour with no gaps. " +
            "Simplify all clothes, hair, and props into BIG, WIDE, EASY-TO-COLOR closed regions with NO tiny narrow gaps."
    }

    fun colorize(referenceCount: Int): String = if (referenceCount <= 0) {
        COLORIZE
    } else {
        "Color this exact black-and-white coloring book page cleanly for children. " +
            "Use the EXACT character colors (skin, hair, fur, clothes, eyes) from the attached character reference image(s) " +
            "(the first attached image is the line art to color; the remaining $referenceCount attached image(s) are character references). " +
            "Fill every enclosed area with ONE flat, bright, highly saturated solid color (no gradients, no texture, no shading), " +
            "suitable for a color E-Ink screen. CRITICAL: Do NOT move, shift, erase, or redraw any black outline. " +
            "Keep the exact composition and pixel positions identical to the black-and-white line drawing. Output the same 3:4 image."
    }

    const val COLORIZE =
        "Color this exact coloring page like a finished children's crayon artwork. Keep EVERY black line exactly " +
            "where it is — do not move, add, remove or thicken any line, keep the exact same composition and size. " +
            "Fill each closed region with ONE flat, bright, highly saturated color (no gradients, no texture, no " +
            "shading), suitable for a color E-Ink screen. Output the same 3:4 image."

    /** Alphabet helper: A–Z themed objects (English model prompt words, matching built-in packs). */
    val ALPHABET_OBJECTS = listOf(
        "apple", "bear", "cat", "dog", "egg", "fish", "grapes", "house", "ice cream", "jellyfish", "kite", "lion",
        "moon", "nest", "octopus", "penguin", "queen's crown", "rainbow", "sun", "tree", "umbrella", "volcano",
        "whale", "xylophone", "yo-yo", "zebra",
    )
}
