package cc.gaoxun.mp3player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    @Test
    fun matchesAnyFieldIgnoringCaseAndWidth() {
        assertTrue(matchesSearch("amazing", "Amazing Grace", "Traditional", null))
        assertTrue(matchesSearch("ＢＥＡＲ", "Bear", "Test Band", "Forest"))
        assertTrue(matchesSearch("forest", "Bear", "Test Band", "Forest"))
        assertTrue(matchesSearch("民歌", "茉莉花", "江苏民歌", null))
        assertTrue(matchesSearch("아리", "아리랑", "한국 민요", null))
        assertFalse(matchesSearch("zebra", "Bear", null, null))
    }

    @Test
    fun everyWordMustMatch() {
        assertTrue(matchesSearch("bear band", "Bear", "Test Band", null))
        assertTrue(matchesSearch("茉莉　江苏", "茉莉花", "江苏民歌", null))
        assertFalse(matchesSearch("bear grace", "Bear", "Test Band", null))
    }

    @Test
    fun katakanaMatchesHiragana() {
        assertTrue(matchesSearch("サクラ", "さくらさくら", null, null))
        assertTrue(matchesSearch("さくら", "サクラ", null, null))
    }
}
