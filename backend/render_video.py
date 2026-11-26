import array, math, os, pathlib, re, subprocess, wave
from PIL import Image,ImageDraw,ImageFont

WATERMARK='المهندس خالد سلمان'
VOICE={'zh':'cmn','fr':'fr-fr','pt':'pt-br','en':'en-us','no':'nb'}
def run(args,timeout=180,input=None):
 p=subprocess.run(args,input=input,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=timeout)
 if p.returncode:raise RuntimeError(p.stderr[-1600:].decode(errors='replace'))
 return p.stdout

def srt_stamp(ms):
 return f'{ms//3600000:02}:{ms//60000%60:02}:{ms//1000%60:02},{ms%1000:03}'
def srt(rows):
 return '\n'.join(f"{i+1}\n{srt_stamp(r['start_ms'])} --> {srt_stamp(r['end_ms'])}\n{r['translation']}\n" for i,r in enumerate(rows))
def ass_stamp(ms):return srt_stamp(ms)[1:11].replace(',','.')
def ass(rows):
 head='''[Script Info]
ScriptType: v4.00+
PlayResX: 640
PlayResY: 360
WrapStyle: 0
ScaledBorderAndShadow: yes
[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Default,Noto Sans,22,&H00FFFFFF,&H00FFFFFF,&H00141A24,&H80202020,0,0,0,0,100,100,0,0,1,2,1,2,34,34,20,1
[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
'''
 return head+''.join(f"Dialogue: 0,{ass_stamp(r['start_ms'])},{ass_stamp(r['end_ms'])},Default,,0,0,0,,"+re.sub(r'[{}\\\\\r\n]',' ',r['translation'])+'\n' for r in rows)
def badge(path):
 font=ImageFont.truetype('/usr/share/fonts/truetype/noto/NotoSansArabic-Bold.ttf',27,layout_engine=ImageFont.Layout.RAQM)
 im=Image.new('RGBA',(330,66));d=ImageDraw.Draw(im);d.rounded_rectangle((0,1,328,64),radius=16,fill=(8,22,37,220),outline=(115,240,215,230),width=2)
 d.text((306,32),WATERMARK,font=font,fill=(255,255,255),anchor='rm',direction='rtl');d.ellipse((14,26,27,39),fill=(115,240,215,245));im.save(path)

def dubbing(folder,rows,lang,duration,progress):
 pcm=folder/'dub.wav'; tmp=folder/'utterance.wav'; rate=22050; cursor=0
 with wave.open(str(pcm),'wb') as out:
  out.setparams((1,2,rate,0,'NONE','not compressed'))
  def silence(n):
   while n>0:k=min(n,rate*10);out.writeframesraw(bytes(2*k));n-=k
  for i,r in enumerate(rows):
   at=max(cursor,round(r['start_ms']*rate/1000)); end=round(r['end_ms']*rate/1000); size=end-at
   if size<rate*.07:continue
   run(['espeak-ng','-b','1','-v',VOICE.get(lang,lang),'-s','160','-w',str(tmp),'--stdin'],20,r['translation'].encode())
   with wave.open(str(tmp),'rb') as a: ratio=max(1.0,(a.getnframes()/a.getframerate())/(size/rate))
   factors=[]
   while ratio>2:factors.append(2.0);ratio/=2
   factors.append(ratio)
   raw=run(['ffmpeg','-nostdin','-v','error','-i',str(tmp),'-af',','.join(f'atempo={x:.5f}' for x in factors),'-ac','1','-ar',str(rate),'-f','s16le','pipe:1'],30)
   silence(at-cursor);out.writeframesraw(raw[:2*size]);cursor=at+min(size,len(raw)//2)
   progress('dubbing',84+int(4*(i+1)/len(rows)))
  silence(max(0,round(duration*rate)-cursor))
 return pcm

def finish(folder,rows,lang,duration,mode,progress):
 folder=folder.resolve(); caption=folder/'captions.ass';caption.write_text(ass(rows),encoding='utf-8')
 (folder/'translation.srt').write_text(srt(rows),encoding='utf-8');badge(folder/'badge.png')
 audio=dubbing(folder,rows,lang,duration,progress) if mode=='dub' else None
 flags=['ffmpeg','-nostdin','-y','-v','error','-filter_complex_threads','1','-threads','1','-protocol_whitelist','file','-i',str(folder/'upload'),'-loop','1','-framerate','25','-i',str(folder/'badge.png')]
 if audio:flags+=['-i',str(audio)]
 filters=f"[0:v]scale=w='min(960,iw)':h='min(960,ih)':force_original_aspect_ratio=decrease:force_divisible_by=2,fps=25,setsar=1,ass='{caption}'[sub];[1:v]scale=110:-1[mark];[sub][mark]overlay=x='8+max(0,W-w-16)*clip(0.5+0.55*cos(t*1.1),0,1)':y='8+max(0,H-h-max(44,H*0.23)-8)*clip(0.46+0.56*sin(t*0.95),0,1)':eval=frame[v]"
 flags+=['-filter_complex',filters,'-map','[v]','-map','2:a:0' if audio else '0:a:0','-c:v','libx264','-threads','1','-preset','ultrafast','-crf','27','-pix_fmt','yuv420p','-c:a','aac','-b:a','96k','-map_metadata','-1','-t',str(duration),'-movflags','+faststart','-fs',str(260*1024*1024),str(folder/'result.mp4')]
 progress('rendering',89);run(flags,1800)
 out=folder/'result.mp4'; measured=float(run(['ffprobe','-v','error','-show_entries','format=duration','-of','csv=p=0',str(out)],25));
 if abs(measured-duration)>max(.45,duration*.005):raise ValueError('incomplete_render')
 return out
