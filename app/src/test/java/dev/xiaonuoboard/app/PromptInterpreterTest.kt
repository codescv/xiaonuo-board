package dev.xiaonuoboard.app

import dev.xiaonuoboard.app.ai.GeminiException
import dev.xiaonuoboard.app.ai.PromptInterpreter
import dev.xiaonuoboard.app.data.RefCharacter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PromptInterpreterTest {

    private val library = listOf(
        RefCharacter("c1", "艾莎", 100L),
        RefCharacter("c2", "安娜", 200L),
        RefCharacter("c3", "布鲁伊", 300L),
        RefCharacter("c4", "宾果", 400L),
        RefCharacter("c5", "面包超人", 500L),
    )

    @Test
    fun instructionIncludesCharactersSelectionAndMode() {
        val typedPrompt = PromptInterpreter.instruction(library, listOf("c1", "c3"), "  艾莎和布鲁伊堆雪人  ")
        assertTrue(typedPrompt.contains("c1: 艾莎"))
        assertTrue(typedPrompt.contains("c5: 面包超人"))
        assertTrue(typedPrompt.contains("Pre-selected character ids: c1, c3"))
        assertTrue(typedPrompt.contains("Typed request: 艾莎和布鲁伊堆雪人"))
        assertTrue(typedPrompt.contains("at most ${PromptInterpreter.MAX_CHARACTERS}"))

        val audioPrompt = PromptInterpreter.instruction(emptyList(), emptyList(), "   ")
        assertTrue(audioPrompt.contains("(none)"))
        assertTrue(audioPrompt.contains("Transcribe the attached audio"))
        assertFalse(audioPrompt.contains("Pre-selected character ids:"))
    }

    @Test
    fun parsePreservesOrderDropsUnknownAppendsMissingSelectedAndCaps() {
        val reply = """
            {"transcript":"安娜和艾莎玩雪","title":"一二三四五六七八九十一二三四五六七八九十","subject":"{C1} and {C2} build a snowman.","character_ids":["c2","unknown","c2","c1"]}
        """.trimIndent()
        val parsed = PromptInterpreter.parse(reply, library, selectedIds = listOf("c3", "c1", "ghost"))
        assertEquals("安娜和艾莎玩雪", parsed.transcript)
        assertEquals(PromptInterpreter.MAX_TITLE_CHARS, parsed.title.length)
        assertEquals(listOf("c2", "c1", "c3"), parsed.characterIds)
        assertEquals("{C1} and {C2} build a snowman. Also include {C3}.", parsed.subject)
        assertFalse(parsed.isEmpty)

        val cappedReply = """
            {"transcript":"all","title":"Party","subject":"A happy party.","character_ids":["c5","c4","c3","c2","c1"]}
        """.trimIndent()
        val capped = PromptInterpreter.parse(cappedReply, library, selectedIds = listOf("c1"))
        assertEquals(listOf("c5", "c4", "c3", "c2"), capped.characterIds)
        assertEquals("A happy party.", capped.subject)
    }

    @Test
    fun parseToleratesCodeFencesAndProseAndRejectsGarbage() {
        val fenced = """
            Sure! Here is the structured result:
            ```json
            {"transcript":"布鲁伊踢球","title":"布鲁伊踢球","subject":"{C1} kicks a big ball.","character_ids":["c3"]}
            ```
            Enjoy coloring!
        """.trimIndent()
        val parsed = PromptInterpreter.parse(fenced, library, emptyList())
        assertEquals("布鲁伊踢球", parsed.transcript)
        assertEquals(listOf("c3"), parsed.characterIds)
        assertEquals("{C1} kicks a big ball.", parsed.subject)

        for (bad in listOf("", "not json at all", "[1, 2, 3]", "{broken")) {
            try {
                PromptInterpreter.parse(bad, library, emptyList())
                fail("expected GeminiException for '$bad'")
            } catch (_: GeminiException) {
                // expected
            }
        }
    }

    @Test
    fun expandSubjectReplacesPlaceholders() {
        val expanded = PromptInterpreter.expandSubject(
            "{C1} waves at {C2} while {C1} holds a star and {C3} watches.",
            characterCount = 2,
        )
        assertEquals(
            "the character shown in reference image 1 waves at the character shown in reference image 2 " +
                "while the character shown in reference image 1 holds a star and {C3} watches.",
            expanded,
        )
    }

    @Test
    fun instructionAsksForCrossLanguageNameMatchingAndHidesNames() {
        val prompt = PromptInterpreter.instruction(library, emptyList(), "Elsa builds a snowman")
        assertTrue(prompt.contains("nicknames"))
        assertTrue(prompt.contains("near-homophones"))
        assertTrue(prompt.contains("private labels"))
        assertTrue(prompt.contains("separate individuals"))
        assertTrue(prompt.contains("{C1}"))
    }

    @Test
    fun fallbackUsesTheTypedTextAndSelectedCharacters() {
        val both = PromptInterpreter.fallback("  艾莎堆雪人  ", library, listOf("c1", "ghost", "c1", "c3"))
        assertEquals("艾莎堆雪人", both.transcript)
        assertEquals("艾莎堆雪人", both.title)
        assertEquals(listOf("c1", "c3"), both.characterIds)
        assertEquals("艾莎堆雪人 Include {C1} and {C2}.", both.subject)

        val textOnly = PromptInterpreter.fallback("a red balloon", library, emptyList())
        assertEquals("a red balloon", textOnly.subject)
        assertTrue(textOnly.characterIds.isEmpty())

        val charactersOnly = PromptInterpreter.fallback("   ", library, listOf("c2"))
        assertEquals("{C1} smiling and waving hello.", charactersOnly.subject)
        assertEquals("安娜", charactersOnly.title)
        assertFalse(charactersOnly.isEmpty)

        val capped = PromptInterpreter.fallback("", library, listOf("c1", "c2", "c3", "c4", "c5"))
        assertEquals(listOf("c1", "c2", "c3", "c4"), capped.characterIds)
        assertEquals("{C1} and {C2} and {C3} and {C4} smiling and waving hello together.", capped.subject)

        assertTrue(PromptInterpreter.fallback("  ", library, emptyList()).isEmpty)
    }
}
