package com.theblankstate.preamble.ui.components.markdown

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs the two patterns commit 7b10f25 escaped on Android's own regex engine.
 *
 * Android's java.util.regex is ICU, which rejects a `}` that closes nothing.
 * The desktop JVM accepts it, so a JVM unit test passes either way; these
 * checks only mean something on a device or emulator, hence androidTest.
 * Measured on API 35, ICU does accept a lone `]`, so TASK_ITEM compiled there
 * even before its escape; its test is here to run the checklist parse on ICU.
 */
@RunWith(AndroidJUnit4::class)
class IcuRegexOnDeviceTest {

    /** MarkdownParser.TASK_ITEM: every checklist form the chat renders. */
    @Test
    fun markdownTaskItemsParseOnIcu() {
        val blocks = MarkdownParser.parse("- [x] Done\n- [ ] To do\n* [X] Upper case\n+ [✓] Ticked")
        assertEquals(
            listOf(
                MdBlock.Task(depth = 0, checked = true, text = "Done"),
                MdBlock.Task(depth = 0, checked = false, text = "To do"),
                MdBlock.Task(depth = 0, checked = true, text = "Upper case"),
                MdBlock.Task(depth = 0, checked = true, text = "Ticked"),
            ),
            blocks,
        )
    }

    /**
     * AiChatScreen.SUGGEST_MARKER is a top-level property, so it compiles in the
     * file class's static initializer. Initializing that class is exactly what
     * threw PatternSyntaxException when AI chat or Plan my day opened.
     */
    @Test
    fun aiChatScreenFileInitializesOnIcu() {
        Class.forName(
            "com.theblankstate.preamble.ui.screens.AiChatScreenKt",
            true,
            javaClass.classLoader,
        )
    }
}
