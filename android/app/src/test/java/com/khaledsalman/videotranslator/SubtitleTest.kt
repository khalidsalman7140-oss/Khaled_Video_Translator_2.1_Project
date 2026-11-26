package com.khaledsalman.videotranslator
import org.junit.Assert.*
import org.junit.Test
class SubtitleTest {
 @Test fun time(){assertEquals("01:01:01,007",stamp(3661007));assertEquals("00:00:00,000",stamp(-2))}
 @Test fun srtArabic(){assertEquals("1\n00:00:01,000 --> 00:00:03,125\nأهلاً بك\n",srt(listOf(Segment(1000,3125,"Hello","أهلاً\nبك"))))}
 @Test fun timeLookup(){val a=Segment(900,1550,"A","أ");val b=Segment(2000,2900,"B","ب");assertNull(active(listOf(a,b),899));assertEquals(a,active(listOf(a,b),900));assertNull(active(listOf(a,b),1550));assertEquals(b,active(listOf(a,b),2200))}
 @Test fun empty(){assertEquals("",srt(emptyList()));assertNull(active(emptyList(),0))}
}
