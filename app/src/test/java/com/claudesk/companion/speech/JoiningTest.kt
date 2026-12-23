package com.claudesk.companion.speech

import com.claudesk.companion.speech.Joining.Edge
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** How segments join in a Prompt, in English, 中文 and mixed (M5 WP8). */
class JoiningTest {
    private fun prompt(vararg segments: String): String {
        var text = ""
        var edge = Edge.Break
        for (s in segments) {
            val t = Joining.join(edge, s)
            text += t
            edge = Joining.edgeOf(t)
        }
        return text
    }

    @Test
    fun `English segments are joined by one space, closing marks by none`() {
        assertEquals("Check the build, then run it. Did it pass?", prompt("Check the build", ", then run it.", "Did it pass?"))
    }

    @Test
    fun `Chinese segments are joined by nothing`() {
        assertEquals("请帮我检查一下这个函数。然后把修复的方法告诉我", prompt("请帮我检查一下这个函数。", "然后把修复的方法告诉我"))
        assertEquals("你好，世界", prompt("你好", "，世界"))
    }

    @Test
    fun `beside Chinese there is no space either way`() {
        assertEquals("先跑测试then commit", prompt("先跑测试", "then commit"))
        assertEquals("then commit然后结束", prompt("then commit", "然后结束"))
    }

    @Test
    fun `an unknown Prompt gets a space before English and none before Chinese, a new line neither`() {
        assertEquals(" hello", Joining.join(Edge.Text, "hello"))
        assertEquals("你好", Joining.join(Edge.Text, "你好"))
        assertEquals("hello", Joining.join(Joining.edgeOf("a line\n"), "hello"))
    }

    @Test
    fun `accents and emoji are ordinary text`() {
        assertEquals("café crème 🙂 ok", prompt("café", "crème", "🙂", "ok"))
    }
}
