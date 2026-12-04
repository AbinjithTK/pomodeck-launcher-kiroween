package com.ajstudio.pomodecklauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickChatTest {
    private val open = QuickChat.open(QuickChatState())

    @Test fun `send puts a waiting turn in and marks busy`() {
        val s = QuickChat.send(open, "  what is 12 times 7 ")
        assertTrue(s.busy)
        assertEquals("what is 12 times 7", s.turns.single().question)
        assertNull(s.turns.single().answer)
    }

    @Test fun `empty text and a second send while busy change nothing`() {
        assertEquals(open, QuickChat.send(open, "   "))
        val s = QuickChat.send(open, "one")
        assertEquals(s, QuickChat.send(s, "two"))
    }

    @Test fun `reply fills the waiting turn, frees the bubble and learns the thread`() {
        val s = QuickChat.reply(QuickChat.send(open, "hi"), threadId = 7, msgId = 42, text = "Hello")
        assertFalse(s.busy)
        assertEquals(7L, s.threadId)
        assertEquals(QuickAnswer("Hello", 42), s.turns.single().answer)
    }

    @Test fun `a follow up keeps the first exchange and answers the second`() {
        var s = QuickChat.reply(QuickChat.send(open, "one"), 7, 1, "A")
        s = QuickChat.reply(QuickChat.send(s, "two"), 7, 3, "B")
        assertEquals(listOf("one", "two"), s.turns.map { it.question })
        assertEquals(listOf("A", "B"), s.turns.map { it.answer?.text })
    }

    @Test fun `the whole talk is kept and only a very long one drops its oldest`() {
        var s = open
        val qs = (1..QuickChat.MAX_TURNS + 2).map { "q$it" }
        for (q in qs) s = QuickChat.reply(QuickChat.send(s, q), 1, null, q.uppercase())
        assertEquals(qs.takeLast(QuickChat.MAX_TURNS), s.turns.map { it.question })
    }

    @Test fun `a failure shows the warm line and never leaves the bubble busy`() {
        val s = QuickChat.fail(QuickChat.send(open, "hi"))
        assertFalse(s.busy)
        assertEquals(Warm.CANT_REACH, s.turns.single().answer?.text)
        // and the person can ask again at once
        assertTrue(QuickChat.send(s, "again").busy)
    }

    @Test fun `a blank reply becomes the warm line`() {
        val s = QuickChat.reply(QuickChat.send(open, "hi"), 1, 2, " ")
        assertEquals(Warm.CANT_REACH, s.turns.single().answer?.text)
    }

    @Test fun `a reply that arrives while the bubble is hidden is waiting when it opens`() {
        val closed = QuickChat.close(QuickChat.send(open, "hi"))
        val back = QuickChat.open(QuickChat.reply(closed, 7, 1, "Hello"))
        assertEquals("Hello", back.turns.single().answer?.text)
        assertFalse(back.busy)
    }

    @Test fun `a reply after New never lands on the new talk`() {
        val fresh = QuickChat.newChat(QuickChat.send(open, "old"))
        assertEquals(fresh, QuickChat.reply(fresh, 7, 1, "late"))
        assertTrue(QuickChat.send(fresh, "new").nextId > 2)
    }

    @Test fun `close only hides and New clears`() {
        val talk = QuickChat.reply(QuickChat.send(open, "hi"), 7, 1, "Hello")
        val hidden = QuickChat.close(talk)
        assertFalse(hidden.open)
        assertEquals(1, hidden.turns.size)
        val fresh = QuickChat.newChat(QuickChat.open(hidden))
        assertTrue(fresh.turns.isEmpty()); assertTrue(fresh.open); assertNull(fresh.threadId)
    }

    @Test fun `a file goes with the next message and a file alone still asks`() {
        val f = QuickFile("/c/shot.jpg", "Screenshot", isImage = true)
        val s = QuickChat.send(QuickChat.attach(open, f), "")
        assertEquals("What's in this picture?", s.turns.single().question)
        assertEquals("/c/shot.jpg", s.turns.single().file)
        assertNull(s.file)
        assertNull(QuickChat.detach(QuickChat.attach(open, f)).file)
    }

    @Test fun `open full chat gives the thread that holds the exchange`() {
        assertNull(QuickChat.threadForFullChat(QuickChat.send(open, "hi")))
        assertEquals(7L, QuickChat.threadForFullChat(QuickChat.reply(QuickChat.send(open, "hi"), 7, 1, "Hello")))
    }

    @Test fun `widget asks are spotted by rules`() {
        assertTrue(QuickChat.isWidgetAsk("make me a calorie tracker"))
        assertTrue(QuickChat.isWidgetAsk("Add a water counter"))
        assertTrue(QuickChat.isWidgetAsk("a widget for my shopping list"))
        assertFalse(QuickChat.isWidgetAsk("what is 12 times 7"))
        assertFalse(QuickChat.isWidgetAsk("open Clock"))
        assertFalse(QuickChat.isWidgetAsk("how is my step tracker doing"))
    }

    @Test fun `a widget ask with a matching template offers it and a draw button`() {
        val a = QuickChat.widgetAnswer("make me a calorie tracker")
        assertTrue(a.text.contains("Tracker"))
        assertEquals(QuickAct.DRAW_WIDGET, a.buttons.first().act)
        val s = QuickChat.local(open, "make me a calorie tracker", a, "make me a calorie tracker")
        assertFalse(s.busy)
        assertEquals("make me a calorie tracker", s.widgetText)
    }

    @Test fun `a widget ask with no template offers to build it from the words`() {
        val a = QuickChat.widgetAnswer("make a widget that shows my cat's mood")
        assertEquals(QuickChat.WIDGET_CUSTOM, a.text)
        assertFalse(a.text.contains("—"))
        assertNotNull(a.buttons.firstOrNull { it.act == QuickAct.DRAW_WIDGET })
    }

    @Test fun `a local answer is ignored while a question is waiting`() {
        val s = QuickChat.send(open, "hi")
        assertEquals(s, QuickChat.local(s, "x", QuickAnswer("y")))
    }
}
