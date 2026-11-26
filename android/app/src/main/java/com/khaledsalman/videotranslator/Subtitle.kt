package com.khaledsalman.videotranslator
import java.util.Locale
internal data class Segment(val start:Long,val end:Long,val original:String,val translated:String)
internal fun stamp(ms:Long):String { val v=ms.coerceAtLeast(0);return String.format(Locale.ROOT,"%02d:%02d:%02d,%03d",v/3600000,v/60000%60,v/1000%60,v%1000) }
internal fun srt(parts:List<Segment>)=parts.mapIndexed { i,s -> "${i+1}\n${stamp(s.start)} --> ${stamp(s.end)}\n${s.translated.trim().replace(Regex("[\\r\\n]+")," ")}\n" }.joinToString("\n")
internal fun active(parts:List<Segment>,at:Long):Segment? {var l=0;var r=parts.lastIndex;var found=-1;while(l<=r){val m=(l+r) ushr 1;if(parts[m].start<=at){found=m;l=m+1}else r=m-1};return parts.getOrNull(found)?.takeIf{at<it.end}}
