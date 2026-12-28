@file:Suppress("DEPRECATION")

package app.gameport.feature.auth

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.EditProcessor
import androidx.compose.ui.text.input.SetComposingTextCommand
import androidx.compose.ui.text.input.TextFieldValue
import app.gameport.core.model.steamGuardCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The field of the screen, under a keyboard that holds the word being typed: such a keyboard sends all of it again at each letter, and the field replaces what it had of it. */
class CodeFieldTest {
    private fun type(code: String): GuardCodeField {
        val editor = EditProcessor()
        val field = GuardCodeField()
        for (end in 1..code.length) {
            val typed = editor.apply(listOf(SetComposingTextCommand(code.take(end), 1))).text
            field.onTyped(typed)
            // What Compose does when the text is not the one the keyboard wrote: it starts from the new text, and the word is no longer held, so its letters would come twice.
            if (field.text != typed) editor.reset(TextFieldValue(field.text, TextRange(field.text.length)), null)
        }
        return field
    }

    @Test
    fun `the code comes out as it was typed`() {
        for (typed in listOf("k7xqp", "K7XQP", "k7 xqp", "k7xqp2r")) assertEquals(steamGuardCode(typed), steamGuardCode(type(typed).text))
    }

    @Test
    fun `a code can be sent once it is whole`() {
        assertFalse(type("k7 xq").ready)
        assertTrue(type("k7 xqp").ready)
    }
}
