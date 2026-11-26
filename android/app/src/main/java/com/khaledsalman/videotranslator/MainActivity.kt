package com.khaledsalman.videotranslator
import android.app.AlertDialog
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity:ComponentActivity(){
 private val ui=Handler(Looper.getMainLooper());private val executor=Executors.newSingleThreadExecutor();private val prefs by lazy{getSharedPreferences("video",0)}
 private val bg=0xff0b182a.toInt();private val mint=0xff67e8c1.toInt();private val faded=0xffbdd3e4.toInt()
 private lateinit var body:LinearLayout;private var display:TextView?=null;private var selection:TextView?=null
 private var video:VideoView?=null;private var caption:TextView?=null;private var parts:List<Segment> = emptyList()
 private var file:Uri?=null;private var name="";private var size=-1L;private var english=false;private var export=""
 @Volatile private var busy=false;@Volatile private var closed=false;private var screen="home";private var line="";private var last:JSONObject?=null
 private fun t(ar:String,en:String)=if(english)en else ar
 private val pick=registerForActivityResult(ActivityResultContracts.OpenDocument()){u->if(u!=null){
  file=u;runCatching{contentResolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
  name=t("فيديو مختار","Selected video");size=-1
  runCatching{contentResolver.query(u,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{if(it.moveToFirst()){name=it.getString(0)?:name;size=if(it.isNull(1))-1 else it.getLong(1)}}};selection?.text=name
 }}
 private var pendingVideo="";private var sourceLink="";private var enableLink=false
 private val saveVideo=registerForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")){dest->val path=pendingVideo;if(dest!=null&&path.isNotBlank())executor.execute{try{val c=connection(path);try{if(c.responseCode!=200)throw IllegalStateException("video_expired");c.inputStream.use{input->contentResolver.openOutputStream(dest,"wt")?.use{input.copyTo(it)}?:error("output")};ui.post{toast(t("حُفظ الفيديو","Video saved"))}}finally{c.disconnect()}}catch(e:Exception){ui.post{toast(t("تعذر حفظ الفيديو أو انتهت صلاحية النتيجة","Video could not be saved or expired"))}}}}
 private val saveTxt=registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){write(it)}
 private val saveSrt=registerForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")){write(it)}
 override fun onCreate(b:Bundle?){super.onCreate(b);english=prefs.getBoolean("english",false);export=b?.getString("export").orEmpty();pendingVideo=b?.getString("pendingVideo").orEmpty();val pending=prefs.getString("job","").orEmpty();home();if(pending.isNotEmpty())resumeJob(pending)}
 override fun onSaveInstanceState(b:Bundle){b.putString("export",export);b.putString("pendingVideo",pendingVideo);super.onSaveInstanceState(b)}
 override fun onDestroy(){closed=true;ui.removeCallbacksAndMessages(null);video?.stopPlayback();executor.shutdownNow();super.onDestroy()}
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun page(s:String){screen=s;video?.stopPlayback();video=null;caption=null;display=null;selection=null
  val scroll=ScrollView(this).apply{isFillViewport=true;background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(0xff15304a.toInt(),bg,0xff10283a.toInt()))}
  body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=if(english)View.LAYOUT_DIRECTION_LTR else View.LAYOUT_DIRECTION_RTL;setPadding(dp(22),dp(20),dp(22),dp(32))};scroll.addView(body);setContentView(scroll)
  if(Build.VERSION.SDK_INT>=35){scroll.setOnApplyWindowInsetsListener{v,i->val r=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(r.left,r.top,r.right,r.bottom);i};scroll.requestApplyInsets()}
 }
 private fun text(s:String,n:Float=16f,c:Int=faded)=TextView(this).apply{text=s;textSize=n;setTextColor(c);setPadding(0,dp(8),0,dp(8));if(n>22)typeface=Typeface.DEFAULT_BOLD;body.addView(this)}
 private fun btn(s:String,main:Boolean=false,f:()->Unit){body.addView(Button(this).apply{text=s;isAllCaps=false;setTextColor(if(main)bg else Color.WHITE);background=GradientDrawable().apply{cornerRadius=dp(14).toFloat();setColor(if(main)mint else 0xff234359.toInt())};setOnClickListener{f()}},LinearLayout.LayoutParams(-1,dp(47)).apply{topMargin=dp(10)})}
 private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
 private fun status(s:String){line=s;ui.post{if(!closed)display?.text=s}}
 private val codes="ar,en,fr,es,de,it,pt,ru,zh,ja,ko,hi,id,tr,pl,nl,uk,vi,th,sv,fa,el,cs".split(',')
 private val labels="العربية|English|Français|Español|Deutsch|Italiano|Português|Русский|中文|日本語|한국어|हिन्दी|Indonesia|Türkçe|Polski|Nederlands|Українська|Tiếng Việt|ไทย|Svenska|فارسی|Ελληνικά|Čeština".split('|')
 private fun home(){page("home");text("KHALED · AI TOOLS",13f,mint);text(t("مترجم الفيديو الذكي","AI Video Translator"),30f,Color.WHITE);text(t("ترجمة مكتوبة ودبلجة اصطناعية وإخراج فيديو MP4.","Subtitles, synthetic dubbing and MP4 export."))
  btn(t("١ · اختر فيديو من الهاتف","1 · Choose a video")){if(!busy)pick.launch(arrayOf("video/*","application/x-matroska","application/octet-stream"))};selection=text(name.ifBlank{t("لم يُختر فيديو","No video selected")},15f,mint)
  val link=EditText(this).apply{setSingleLine();inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI;hint=t("أو الصق رابط YouTube","Or paste a YouTube link");setTextColor(Color.WHITE);setHintTextColor(faded);setText(sourceLink);body.addView(this)}
  val authorized=CheckBox(this).apply{setTextColor(Color.WHITE);text=t("لديّ إذن باستيراد هذا الفيديو","I have permission to import this video");isChecked=enableLink;body.addView(this)}
  btn(t("تشغيل الرابط على YouTube","Play link on YouTube")){val u=youtube(link.text.toString());if(u==null)toast(t("أدخل رابط YouTube لفيديو واحد","Enter a single YouTube video URL"))else runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(u)))}.onFailure{toast(t("لا يوجد متصفح متاح","No browser available"))}}
  text(t("٢ · لغة الترجمة","2 · Target language"));val choose=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,labels);setSelection(prefs.getInt("lang",0).coerceIn(0,codes.lastIndex));body.addView(this)}
  val dub=CheckBox(this).apply{setTextColor(Color.WHITE);text=t("استبدال الصوت بدبلجة اصطناعية", "Replace audio with synthetic dubbing");body.addView(this)}
  btn(t("ترجمة ملف الهاتف","Translate phone video"),true){val u=file;if(u==null)toast(t("اختر فيديو أولًا","Choose a video first"))else if(!busy){prefs.edit().putInt("lang",choose.selectedItemPosition).apply();begin(u,codes[choose.selectedItemPosition],if(dub.isChecked)"dub" else "subs")}}
  btn(t("استيراد الرابط وترجمته","Import and translate link")){if(!busy){sourceLink=link.text.toString();enableLink=authorized.isChecked;val u=youtube(sourceLink);when{u==null->toast(t("رابط YouTube غير صالح","Invalid YouTube link"));!enableLink->toast(t("أكّد إذن الاستيراد أولًا","Confirm permission to import first"));else->begin(null,codes[choose.selectedItemPosition],if(dub.isChecked)"dub" else "subs",u)}}}
  if(!busy&&prefs.contains("job"))btn(t("متابعة المعالجة السابقة","Resume previous job")){resumeJob(prefs.getString("job","").orEmpty())}
  display=text(line,15f,mint)
  btn(t("سجل الفيديوهات","Video history")){history()};btn(t("English interface","الواجهة العربية")){english=!english;prefs.edit().putBoolean("english",english).apply();home()};btn(t("المهندس خالد سلمان","Engineer Khaled Salman")){about()}
  text(t("المعالجة على خادم الخدمة عبر الإنترنت. لا ترفع فيديو لا تملك إذن معالجته.","Processing takes place on the service server. Upload only videos you may process."),13f);text("© 2027 · Khaled Salman",13f,mint)
 }
 private fun base()=BuildConfig.DEFAULT_SERVER
 private fun validUrl(s:String)=runCatching{val u=java.net.URI(s);u.scheme=="https"&&u.host!=null&&u.userInfo==null&&(u.path.isNullOrEmpty()||u.path=="/")&&u.query==null&&u.fragment==null}.getOrDefault(false)
 private fun connection(path:String):HttpURLConnection {val base=base();if(!validUrl(base))throw IllegalArgumentException("no_server");return (URL(base+path).openConnection() as HttpURLConnection).apply{connectTimeout=35000;readTimeout=90000;instanceFollowRedirects=false;setRequestProperty("Accept","application/json")} }
 private fun result(c:HttpURLConnection):JSONObject{val code=c.responseCode;val stream=if(code in 200..299)c.inputStream else c.errorStream;val raw=stream?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}.orEmpty();if(code !in 200..299){val detail=runCatching{JSONObject(raw).getString("detail")}.getOrDefault("http_$code");throw IllegalStateException(if(code==401)"unauthorized" else detail)};return JSONObject(raw)}
 private fun request(path:String):JSONObject {val c=connection(path);try{return result(c)}finally{c.disconnect()}}
 private fun retryGet(path:String):JSONObject {var failure:Exception?=null;repeat(3){try{return request(path)}catch(e:Exception){if(e !is java.io.IOException&&e.message !in listOf("http_502","http_503","http_504"))throw e;failure=e;if(it<2)Thread.sleep(1500L*(it+1))}};throw failure!!}
 private fun youtube(raw:String):String?=runCatching{val u=java.net.URI(raw.trim());if(u.scheme!="https"||u.userInfo!=null||u.port!=-1)return null;val parts=u.path.trim('/').split('/');val code=when(u.host?.lowercase()){ "youtu.be"->parts.singleOrNull();"youtube.com","www.youtube.com","m.youtube.com"->if(parts==listOf("watch"))Uri.parse(raw.trim()).getQueryParameter("v") else if(parts.size==2&&parts[0] in listOf("shorts","embed","live"))parts[1] else null;else->null};code?.takeIf{Regex("[a-zA-Z0-9_-]{11}").matches(it)}?.let{"https://www.youtube.com/watch?v=$it"}}.getOrNull()
 private fun error(e:Exception):String {val code=e.message.orEmpty();return when {code=="youtube_update"->t("خادم Render يحتاج تحديثًا لاستيراد YouTube. يمكنك تشغيل الرابط أو اختيار ملف الهاتف.","The Render server needs an update for YouTube import. You can play the link or choose a local file.");code in listOf("youtube_unavailable","youtube_timeout","youtube_live_unsupported","youtube_disabled")->t("YouTube لم يسمح باستيراد الفيديو أو أن الرابط غير متاح. جرّب رفع الملف الأصلي.","YouTube import is unavailable. Try uploading the original file.");code=="model_unavailable"->t("تعذر تجهيز نموذج هذه اللغة؛ أعد المحاولة لاحقًا","Language model unavailable; retry later");code in listOf("http_502","http_503","http_504","decode_timeout","upload_timeout")||e is java.net.SocketTimeoutException->t("الخدمة لم تستجب في الوقت المتاح. انتظر قليلًا ثم أعد المحاولة أو جرّب مقطعًا أقصر.","Service timed out. Retry shortly or use a shorter clip.");code in listOf("invalid_video","audio_decode_failed","unreadable")->t("تعذر قراءة الفيديو. جرّب ملف MP4 يعمل على هاتفك.","Could not read the video; try a playable MP4.");code=="processing_error"||code=="incomplete_render"->t("تعطلت معالجة هذا الفيديو على الخادم. جرّب مقطعًا أقصر أو الترجمة بدون دبلجة.","Server processing failed. Try a shorter clip or subtitles only.");code=="no_server"->t("اضبط رابط خادم HTTPS أولًا","Configure an HTTPS server first");code=="unauthorized"->t("رمز الخادم غير صحيح","Invalid server token");code.startsWith("unsupported_source") -> t("لغة الفيديو غير متاحة للترجمة في هذا الإصدار: ","Unsupported source language: ")+code.substringAfter(':');code in listOf("no_audio","no_speech")->t("لم يوجد كلام أو مسار صوتي قابل للمعالجة","No usable audio or speech detected");code=="duration_limit"||code=="upload_limit"->t("الفيديو يتجاوز حد الحجم أو المدة","Video exceeds size or duration limit");code=="job_expired"->t("انتهت المهمة أو أعيد تشغيل الخادم؛ أعد الرفع","Job expired or the server restarted; upload again");code=="busy_try_later"->t("الخادم مشغول؛ جرّب لاحقًا","Server busy; try later");else->t("تعذرت المعالجة أو الاتصال","Processing or connection failed")}}
 private fun begin(u:Uri?,target:String,mode:String,link:String?=null){if(!validUrl(base())){toast(t("خدمة المعالجة غير مهيأة في هذا الإصدار. اطلب النسخة المرتبطة من الناشر.","Service unavailable in this build; ask the publisher for a connected build."));return};if(prefs.contains("job")){resumeJob(prefs.getString("job","").orEmpty());return};busy=true;status(t("جارٍ الاتصال بالخدمة…","Connecting to the service…"));val title=if(link==null)name else "YouTube · "+link.substringAfterLast("=");val len=if(link==null)size else -1L;val idPayload=JSONObject().put("title",title).put("uri",u?.toString().orEmpty()).put("youtube",link.orEmpty());executor.execute{
  try{
   val cap=retryGet("/v1/capabilities");val max=cap.getLong("max_bytes");if(len>max)throw IllegalStateException("upload_limit")
   if(link!=null&&!cap.optBoolean("youtube_import"))throw IllegalStateException("youtube_update")
   val c=connection("/v1/jobs${if(link!=null)"/youtube" else ""}?target=$target&mode=$mode");try{c.requestMethod="POST";c.doOutput=true;c.setRequestProperty("Content-Type",if(link!=null)"application/json" else "application/octet-stream")
    if(link!=null){val data=JSONObject().put("url",link).put("authorized",true).toString().toByteArray();c.setFixedLengthStreamingMode(data.size);c.outputStream.use{it.write(data)}}else{if(len>0)c.setFixedLengthStreamingMode(len) else c.setChunkedStreamingMode(65536)
    val stream=contentResolver.openInputStream(requireNotNull(u))?:error("unreadable")
    stream.use{input->c.outputStream.use{out->val buffer=ByteArray(65536);var total=0L;var last=0L;while(true){if(closed)throw InterruptedException();val n=input.read(buffer);if(n<0)break;total+=n;if(total>max)throw IllegalStateException("upload_limit");out.write(buffer,0,n);val now=SystemClock.elapsedRealtime();if(now-last>450){last=now;status(t("رفع الفيديو: ","Uploading: ")+if(len>0)"${(100*total/len).coerceAtMost(100)}%" else "${total/(1024*1024)} MB")}}}}
    }
    idPayload.put("id",result(c).getString("id"));prefs.edit().putString("job",idPayload.toString()).apply()
   }finally{c.disconnect()};poll(idPayload)
  }catch(e:Exception){status(error(e))}finally{busy=false}
 }}
 private fun resumeJob(raw:String){if(busy)return;busy=true;executor.execute{try{poll(JSONObject(raw))}catch(e:Exception){status(error(e))}finally{busy=false}}}
 private fun poll(j:JSONObject){val id=j.getString("id");val start=SystemClock.elapsedRealtime();var retry=0
  while(!closed&&SystemClock.elapsedRealtime()-start<2*60*60*1000L){
   val d=try{request("/v1/jobs/$id").also{retry=0}}catch(e:Exception){if(e.message=="job_expired"||e.message=="unauthorized"){prefs.edit().remove("job").apply();throw e};if(++retry>8)throw e;Thread.sleep(6000);continue}
   when(d.getString("status")){
    "error"->{prefs.edit().remove("job").apply();throw IllegalStateException(d.getString("error"))}
    "done"->{val r=d.getJSONObject("result").put("title",j.getString("title")).put("uri",j.optString("uri")).put("youtube",j.optString("youtube"));val dir=File(filesDir,"history").apply{mkdirs()};File(dir,"${System.currentTimeMillis()}.json").writeText(r.toString());dir.listFiles()?.sortedByDescending{it.name}?.drop(35)?.forEach{it.delete()};prefs.edit().remove("job").apply();ui.post{if(!closed)show(r)};return}
    else->{val stage=when(d.optString("stage")){"youtube"->t("استيراد فيديو YouTube","Importing YouTube video");"audio"->t("استخراج الصوت","Extracting audio");"transcribing"->t("التعرف على الكلام","Recognizing speech");"translating"->t("الترجمة","Translating");"dubbing"->t("الدبلجة","Dubbing");"rendering"->t("إنتاج الفيديو","Rendering");else->t("في قائمة الانتظار","Queued")};status("$stage · ${d.optInt("progress")}%")}
   };Thread.sleep(4000)
  }
  if(!closed)status(t("انتهت مهلة الانتظار؛ أغلق التطبيق وافتحه لاستئناف التحقق","Polling paused; reopen to resume"))
 }
 private fun history(){page("history");text(t("سجل الفيديوهات","Video history"),28f,Color.WHITE);btn(t("عودة","Back")){home()};if(!busy&&prefs.contains("job"))btn(t("استئناف متابعة المهمة","Resume job tracking")){home();resumeJob(prefs.getString("job","").orEmpty())}
  val entries=File(filesDir,"history").listFiles()?.sortedByDescending{it.name}.orEmpty();if(entries.isEmpty())text(t("لا توجد نتائج محفوظة","No saved results"));for(f in entries.take(35)){val j=runCatching{JSONObject(f.readText())}.getOrNull()?:continue;btn(j.optString("title")+" • "+j.optString("target")){show(j)};btn(t("حذف من السجل","Delete local entry")){f.delete();history()}}
 }
 private fun plain()=parts.joinToString("\n\n"){"${stamp(it.start)}\n${it.original}\n${it.translated}"}
 private fun show(r:JSONObject){page("result");last=r;val a=r.getJSONArray("segments");parts=(0 until a.length()).map{val x=a.getJSONObject(it);Segment(x.getLong("start_ms"),x.getLong("end_ms"),x.getString("original"),x.getString("translation"))}.sortedBy{it.start}
  text(r.optString("title"),25f,Color.WHITE);text(t("اللغة المكتشفة: ","Detected language: ")+r.optString("source")+" → "+r.optString("target"),16f,mint)
  val path=r.optString("video").takeIf{Regex("/v1/jobs/[a-f0-9]{32}/video").matches(it)}
  if(path!=null){btn(t("معاينة الفيديو الناتج", "Preview rendered video"),true){rendered(r,path)};btn(t("حفظ MP4","Save MP4")){pendingVideo=path;saveVideo.launch("Khaled-Translated.mp4")}}
  if(r.optString("uri").isNotBlank())btn(t("شاهد الفيديو الأصلي مع الترجمة","Play original video with subtitles")){player(r)}
  btn(t("نسخ الترجمة","Copy translation")){val clip=getSystemService(ClipboardManager::class.java);clip.setPrimaryClip(ClipData.newPlainText("translation",parts.joinToString("\n"){it.translated}));toast(t("تم النسخ","Copied"))}
  btn(t("حفظ TXT","Save TXT")){export=plain();saveTxt.launch("translation.txt")};btn(t("حفظ SRT","Save SRT")){export=srt(parts);saveSrt.launch("translation.srt")};btn(t("عودة للرئيسية","Back to home")){home()}
  val b=text(plain(),16f,Color.WHITE);b.setTextIsSelectable(true)
 }
 private fun write(u:Uri?){if(u==null)return;try{contentResolver.openOutputStream(u,"wt")?.use{it.write(export.toByteArray(Charsets.UTF_8))}?:error("stream");toast(t("تم الحفظ","Saved"))}catch(_:Exception){toast(t("تعذر حفظ الملف","Couldn't save file"))}}
 private fun rendered(r:JSONObject,path:String){page("player");val v=VideoView(this);video=v;body.addView(v,LinearLayout.LayoutParams(-1,dp(260)));val controller=MediaController(this);controller.setAnchorView(v);v.setMediaController(controller);v.setOnErrorListener{_,_,_->toast(t("المعاينة غير متاحة أو انتهت صلاحية الفيديو","Video unavailable or expired"));true};v.setVideoURI(Uri.parse(base()+path));v.start();btn(t("رجوع","Back")){show(r)}}
 private fun player(r:JSONObject){page("player");val v=VideoView(this);video=v;body.addView(v,LinearLayout.LayoutParams(-1,dp(228)));caption=text("",21f,Color.WHITE);val control=MediaController(this);control.setAnchorView(v);v.setMediaController(control);v.setOnErrorListener{_,_,_->toast(t("ملف الفيديو غير متاح أو ترميزه لا يعمل على الهاتف","Local video unavailable or codec not supported"));true};v.setVideoURI(Uri.parse(r.optString("uri")));v.start();btn(t("رجوع إلى النص","Back to transcript")){show(r)}
  val tick=object:Runnable{override fun run(){if(video!==v||closed)return;caption?.text=active(parts,v.currentPosition.toLong())?.translated.orEmpty();ui.postDelayed(this,160)}};ui.post(tick)
 }
 private fun about(){page("about");text("المهندس خالد سلمان",28f,Color.WHITE);val i=ImageView(this).apply{assets.open("engineer.jpg").use{setImageDrawable(android.graphics.drawable.Drawable.createFromStream(it,null))};scaleType=ImageView.ScaleType.CENTER_CROP};body.addView(i,LinearLayout.LayoutParams(-1,dp(290)));text(t("هندسة حلول الذكاء الاصطناعي وتطوير التطبيقات والأنظمة.","AI solutions engineering and application development."));text("الملكية الفكرية · المهندس خالد سلمان © 2027");btn(t("عودة","Back")){home()}}
 @Deprecated("Back") override fun onBackPressed(){if(screen=="player")last?.let{show(it)} else if(screen!="home")home() else super.onBackPressed()}
}
