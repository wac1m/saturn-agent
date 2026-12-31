package io.github.pimobile.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyAsrTest {
    @Test
    fun commitAndPartialBuildTheTranscript() {
        val t = TinyAsrTranscript()
        assertEquals("Hello, world", t.apply("""[{"type":"partial","open":[{"text":"Hello,"},{"text":"world"}],"tail":[]}]"""))
        assertEquals("Hello, world", t.apply("""[{"type":"commit","words":[{"text":"Hello,"},{"text":"world"}]}]"""))
        assertEquals("Hello, world how are", t.apply("""[{"type":"partial","open":[{"text":"how"},{"text":"are"}],"tail":[]}]"""))
        // A new partial replaces the previous open words; committed text stays.
        assertEquals("Hello, world there", t.apply("""[{"type":"partial","open":[{"text":"there"}],"tail":[]}]"""))
    }

    @Test
    fun replaceSwapsAllWordsAtFinish() {
        val t = TinyAsrTranscript()
        t.apply("""[{"type":"commit","words":[{"text":"hi"},{"text":"there"}]}]""")
        assertEquals("hi there\n\nfriend", t.apply("""[{"type":"replace","words":[{"text":"hi"},{"text":"there"},{"text":"\n\n"},{"text":"friend"}]}]"""))
    }

    @Test
    fun joinFlagAndCjkDoNotAddSpaces() {
        val t = TinyAsrTranscript()
        assertEquals("你好世界", t.apply("""[{"type":"partial","open":[{"text":"你好"},{"text":"世界"}],"tail":[]}]"""))
        assertEquals("hello, world", t.apply("""[{"type":"replace","words":[{"text":"hello,"},{"text":"world"}]}]"""))
        assertEquals("こんにちは。", t.apply("""[{"type":"replace","words":[{"text":"こんにちは"},{"text":"。"}]}]"""))
    }

    @Test
    fun joinFlagForcesNoSpace() {
        val t = TinyAsrTranscript()
        assertEquals("a-b", t.apply("""[{"type":"replace","words":[{"text":"a"},{"text":"-b","join":true}]}]"""))
    }

    @Test
    fun eouAndGarbageAreIgnored() {
        val t = TinyAsrTranscript()
        assertEquals("ok", t.apply("""[{"type":"commit","words":[{"text":"ok"}]},{"type":"eou","at":1.2,"p":0.9}]"""))
        assertEquals("ok", t.apply("not json"))
        assertEquals("ok", t.apply(null))
        assertEquals("ok", t.apply("[]"))
    }

    @Test
    fun catalogHasDefaultPackAndLookup() {
        assertNotNull(TinyAsr.pack("en-es-it-pt.tzf"))
        assertEquals("en-es-it-pt.tzf", TinyAsr.defaultPackFor("en").file)
        assertEquals("fr-de.tzf", TinyAsr.defaultPackFor("fr").file)
        assertEquals("zh.tzf", TinyAsr.defaultPackFor("zh").file)
        // Unknown language falls back to the default pack.
        assertEquals(TinyAsr.packs.first().file, TinyAsr.defaultPackFor("xx").file)
        assertTrue(TinyAsr.packs.all { it.file.endsWith(".tzf") && it.languages.isNotEmpty() })
    }

    @Test
    fun languageNames() {
        assertEquals("English", TinyAsr.langName("en"))
        assertEquals("Japanese", TinyAsr.langName("ja"))
        assertEquals("xx", TinyAsr.langName("xx"))
    }
}
