package app.crisis.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ReasoningChannelFilterTest {

    @Test fun passesThroughVisibleText() {
        val f = ReasoningChannelFilter()
        assertEquals("Hello world", f.feed("Hello world"))
    }

    @Test fun stripsCompleteThinkingBlock() {
        val f = ReasoningChannelFilter()
        val input = "Before <|channel>thought reasoning here<channel|> after"
        assertEquals("Before  after", f.feed(input))
    }

    @Test fun stripsThinkingSplitAcrossChunks() {
        val f = ReasoningChannelFilter()
        val a = f.feed("Before <|channel>thought rea")
        val b = f.feed("soning more<channel|> after")
        assertEquals("Before ", a)
        assertEquals(" after", b)
    }

    @Test fun openTagSplitAcrossChunks() {
        val f = ReasoningChannelFilter()
        val a = f.feed("Hi <|chan")
        val b = f.feed("nel>thought x<channel|>!")
        // First chunk: "Hi " visible, "<|chan" buffered as possible delim prefix
        assertEquals("Hi ", a)
        assertEquals("!", b)
    }

    @Test fun closeTagSplitAcrossChunks() {
        val f = ReasoningChannelFilter()
        val a = f.feed("ok <|channel>thought middle<chan")
        val b = f.feed("nel|>done")
        assertEquals("ok ", a)
        assertEquals("done", b)
    }

    @Test fun multipleThinkingBlocks() {
        val f = ReasoningChannelFilter()
        val out = f.feed("a<|channel>thoughtX<channel|>b<|channel>thoughtY<channel|>c")
        assertEquals("abc", out)
    }

    @Test fun nothingButReasoning() {
        val f = ReasoningChannelFilter()
        assertEquals("", f.feed("<|channel>thought hidden<channel|>"))
    }

    @Test fun emptyInput() {
        val f = ReasoningChannelFilter()
        assertEquals("", f.feed(""))
    }
}
