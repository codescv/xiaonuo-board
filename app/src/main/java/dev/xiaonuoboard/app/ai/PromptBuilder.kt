package dev.xiaonuoboard.app.ai

import dev.xiaonuoboard.app.i18n.AppI18n
import dev.xiaonuoboard.app.i18n.AppStrings

/**
 * Prompt templates for the 3-step AI picture pipeline (line art → on-device clean-up → colorize).
 * Characters come from the user's reference pictures attached to the request; the prompts never
 * name them.
 *
 * IMPORTANT: every model prompt string MUST remain English for consistent image generation.
 */
object PromptBuilder {

    enum class Difficulty {
        EASY,
        STANDARD,
        ;

        fun label(strings: AppStrings = AppI18n.strings()): String = strings.promptDifficultyLabel(this)
    }

    private fun complexity(difficulty: Difficulty, referenceCount: Int): String = when (difficulty) {
        Difficulty.EASY -> {
            val shapes = if (referenceCount >= 2) "20 to 36" else "12 to 24"
            val framing = if (referenceCount >= 2) {
                "ALL $referenceCount distinct big foreground characters side by side filling 75% of the page"
            } else {
                "BIG zoomed-in foreground character(s) filling 75% of the page"
            }
            "ULTRA-SIMPLE TODDLER COLORING BOOK PAGE (ages 3-5, designed for a 7-inch tablet): " +
                "extra-thick bold smooth black outlines, ONLY $shapes LARGE open closed shapes, " +
                "$framing, PLAIN SOLID WHITE BACKGROUND, " +
                "ZERO grass blades, ZERO small flowers, ZERO tiny stars, ZERO complex patterns or small details."
        }
        Difficulty.STANDARD -> {
            val framing = if (referenceCount >= 2) {
                "ALL $referenceCount distinct big foreground characters side by side filling 75% of the page"
            } else {
                "BIG zoomed-in foreground character(s) filling 75% of the page"
            }
            "SIMPLE CHUNKY KIDS COLORING BOOK PAGE (ages 4-6, designed for a 7-inch tablet): " +
                "thick bold smooth black outlines, ONLY 20 to 40 LARGE open closed shapes, " +
                "$framing with at most 1-2 simple large props, " +
                "PLAIN CLEAN WHITE BACKGROUND, ZERO cluttered scenery, ZERO tiny leaves, ZERO grass tufts, " +
                "ZERO checkered patterns, ZERO small details."
        }
    }

    /** Reference-aware line-art prompt; the request carries [referenceCount] character pictures first, in order. */
    fun scene(subject: String, referenceCount: Int, difficulty: Difficulty): String {
        val refClause = when {
            referenceCount <= 0 -> ""
            referenceCount == 1 ->
                "The attached image is a character reference (reference image 1). " +
                    "Match the character design, face, hair/ears, and outfit of the character in the attached reference image, " +
                    "simplified into big bold toddler-coloring-book shapes. "
            else ->
                "The $referenceCount attached images are character references, numbered reference image 1 to $referenceCount in the order they are attached. " +
                    "Draw ALL $referenceCount characters as completely SEPARATE, DISTINCT full-body characters side by side — " +
                    "NEVER merge, blend, hybridize, or combine features from different reference images onto one body. " +
                    "Match the character design, face, hair/ears, and outfit of the character(s) in the attached reference image(s), " +
                    "keeping each character strictly faithful ONLY to its own reference image's species, body, head, face, hair or ears, and outfit " +
                    "(Character 1 ONLY from reference image 1, Character 2 ONLY from reference image 2" +
                    (if (referenceCount > 2) ", etc." else "") +
                    "), simplified into big bold toddler-coloring-book shapes. "
        }
        return "Create a black-and-white toddler coloring book page (3:4 vertical portrait). $refClause" +
            "Subject: ${subject.trim()} ${complexity(difficulty, referenceCount)} " +
            "CRITICAL RULES: Pure black thick outlines (#000000) on a pure solid white background (#FFFFFF). " +
            "NO gray tones, NO shading, NO cross-hatching, NO gradients, NO color, NO text, NO watermarks, NO border frame. " +
            "Every shape must be a fully closed contour with no gaps. " +
            "Simplify all clothes, hair, and props into BIG, WIDE, EASY-TO-COLOR closed regions with NO tiny narrow gaps."
    }

    fun colorize(referenceCount: Int): String = if (referenceCount <= 0) {
        COLORIZE
    } else {
        val separateColors = if (referenceCount >= 2) {
            "Keep each character's colors strictly matched to its own reference image " +
                "(Character 1 from reference image 1, Character 2 from reference image 2" +
                (if (referenceCount > 2) ", etc." else "") +
                ") — NEVER swap or blend colors between different characters. "
        } else {
            ""
        }
        "Color this exact black-and-white coloring book page cleanly for children. " +
            "Use the EXACT character colors (skin, hair, fur, clothes, eyes) from the attached character reference image(s) " +
            "(the first attached image is the line art to color; the remaining $referenceCount attached image(s) are character references). " +
            separateColors +
            "Fill every enclosed area with ONE flat, bright, highly saturated solid color (no gradients, no texture, no shading), " +
            "suitable for a color E-Ink screen. CRITICAL: Do NOT move, shift, erase, or redraw any black outline. " +
            "Keep the exact composition and pixel positions identical to the black-and-white line drawing. Output the same 3:4 image."
    }

    const val COLORIZE =
        "Color this exact coloring page like a finished children's crayon artwork. Keep EVERY black line exactly " +
            "where it is — do not move, add, remove or thicken any line, keep the exact same composition and size. " +
            "Fill each closed region with ONE flat, bright, highly saturated color (no gradients, no texture, no " +
            "shading), suitable for a color E-Ink screen. Output the same 3:4 image."
}
