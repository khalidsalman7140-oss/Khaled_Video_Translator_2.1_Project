import asyncio, hmac, json, os, pathlib, shutil, subprocess, tempfile, threading, time, uuid, re
from concurrent.futures import ThreadPoolExecutor
from fastapi import FastAPI, Request, HTTPException
from fastapi.responses import JSONResponse, FileResponse
from render_video import finish
from youtube_source import canonical, fetch
from urllib.error import URLError
from fetch_models import ensure
from starlette.staticfiles import StaticFiles
from faster_whisper import WhisperModel
import ctranslate2, sentencepiece as sp

ROOT=pathlib.Path(os.getenv('MODEL_DIR',pathlib.Path(__file__).parent/'models'))
KEY=os.getenv('APP_TOKEN','').strip()
MAX=int(os.getenv('MAX_UPLOAD_MB','200'))*1024*1024
MAX_SECONDS=int(os.getenv('MAX_VIDEO_SECONDS','1800'))
TTL=int(os.getenv('JOB_TTL_SECONDS','7200'))
LANG=json.loads((pathlib.Path(__file__).parent/'routes.json').read_text())['languages']
SAFE={'mp4','m4v','mov','mkv','webm','avi','3gp','mpeg','mpg','ts'}
app=FastAPI(title='AI Video Translator',docs_url=None,redoc_url=None,openapi_url=None)
lock=threading.Lock(); jobs={}; pool=ThreadPoolExecutor(max_workers=1)
whisper=None
YOUTUBE=os.getenv("ENABLE_YOUTUBE","1")=="1"
LOW_MEMORY=os.getenv("LOW_MEMORY","0")=="1"

def trim_memory():
 if LOW_MEMORY:
  import gc,ctypes
  gc.collect()
  try:ctypes.CDLL(None).malloc_trim(0)
  except AttributeError:pass

def protect(r):
 if KEY and not hmac.compare_digest(r.headers.get('authorization','').encode(),('Bearer '+KEY).encode()):raise HTTPException(401,'unauthorized')


def media(folder):
 src=folder/'upload'; wav=folder/'audio.wav'
 a=subprocess.run(['ffprobe','-v','error','-protocol_whitelist','file','-show_entries','format=format_name,duration:stream=codec_type','-of','json',str(src)],capture_output=True,text=True,timeout=25)
 try:
  m=json.loads(a.stdout); fmt=m['format']['format_name']; duration=float(m['format']['duration']); kinds={x['codec_type'] for x in m.get('streams',[])}
 except (ValueError,KeyError,TypeError):raise ValueError('invalid_video')
 if not any(x in fmt.split(',') for x in ('mov','matroska','webm','avi','mpeg','mpegts','3gp')) or 'video' not in kinds:raise ValueError('invalid_video')
 if 'audio' not in kinds:raise ValueError('no_audio')
 if not 0<duration<=MAX_SECONDS+0.05:raise ValueError('duration_limit')
 a=subprocess.run(['ffmpeg','-nostdin','-v','error','-protocol_whitelist','file','-threads','1','-i',str(src),'-map','0:a:0','-vn','-t',str(MAX_SECONDS),'-ac','1','-ar','16000','-c:a','pcm_s16le',str(wav)],capture_output=True,timeout=150)
 if a.returncode or not wav.exists() or wav.stat().st_size<3200:raise ValueError('audio_decode_failed')
 return wav,duration

def translate(rows,src,dst):
 if src==dst:return rows
 route=[(src,dst)] if 'en' in (src,dst) else [(src,'en'),('en',dst)]
 for a,b in route:
  d=ensure(f'{a}_{b}')
  tok=sp.SentencePieceProcessor(model_file=str(d/'sentencepiece.model'))
  tr=ctranslate2.Translator(str(d/'model'),device='cpu',compute_type='int8',inter_threads=1,intra_threads=int(os.getenv('CPU_THREADS','2')))
  try:
   for i in range(0,len(rows),16):
    batch=rows[i:i+16]; pieces=[tok.encode(x,out_type=str)[:450] for x in batch]
    res=tr.translate_batch(pieces,beam_size=2,max_decoding_length=350)
    rows[i:i+16]=[tok.decode(o.hypotheses[0]).replace("▁"," ").replace("  "," ").strip() for o in res]
  finally:tr.unload_model();del tr;trim_memory()
 return rows

def write(id,**kw):
 with lock:
  if id in jobs:jobs[id].update(kw)

def work(id,folder,target,mode,youtube=None):
 global whisper
 try:
  if youtube:
   write(id,status='running',stage='youtube',progress=2)
   fetch(youtube,folder,MAX,MAX_SECONDS)
  write(id,status='running',stage='audio',progress=5)
  wav,duration=media(folder)
  write(id,stage='transcribing',progress=12)
  if whisper is None:whisper=WhisperModel(str(ROOT/'whisper'),device='cpu',compute_type='int8',cpu_threads=int(os.getenv('CPU_THREADS','2')),num_workers=1,local_files_only=True)
  import wave, numpy as np
  rows=[]; src=None; certainty=0.0
  with wave.open(str(wav),'rb') as f:
   while True:
    offset=f.tell()/16000
    pcm=f.readframes(45*16000)
    if not pcm:break
    samples=np.frombuffer(pcm,dtype='<i2').astype(np.float32)/32768.0
    if np.max(np.abs(samples))<.001:continue
    stream,info=whisper.transcribe(samples,language=src,beam_size=2,vad_filter=True,condition_on_previous_text=False,word_timestamps=False)
    for x in stream:
     t=x.text.strip(); lo=max(0,round((offset+x.start)*1000)); hi=min(round(duration*1000),round((offset+x.end)*1000))
     if t and hi>lo:
      rows.append({'start_ms':lo,'end_ms':hi,'original':t})
      if src is None:src=info.language;certainty=info.language_probability
    write(id,progress=min(79,12+int(66*(offset+len(samples)/16000)/duration)))
  if LOW_MEMORY:
   whisper=None;trim_memory()
  if not rows:raise ValueError('no_speech')
  if src not in LANG and target!=src:raise ValueError('unsupported_source:'+src)
  write(id,stage='translating',progress=84)
  translated=translate([x['original'] for x in rows],src,target)
  if any(not y for y in translated):raise ValueError('translation_empty')
  for x,y in zip(rows,translated):x['translation']=y
  finish(folder,rows,target,duration,mode,lambda stage,progress:write(id,stage=stage,progress=progress))
  write(id,status='done',stage='complete',progress=100,result={'video':'/v1/jobs/'+id+'/video','source':src,'target':target,'language_confidence':round(certainty,3),'duration_ms':round(duration*1000),'segments':rows},finished=time.time())
 except ValueError as e:
  code=str(e);write(id,status='error',error=code if re.fullmatch(r'[a-z_]+(?::[a-z]{2,3})?',code) else 'processing_error',finished=time.time())
 except URLError:write(id,status='error',error='model_unavailable',finished=time.time())
 except subprocess.TimeoutExpired:write(id,status='error',error='decode_timeout',finished=time.time())
 except Exception:
  import logging;logging.getLogger('video').exception('job failed');write(id,status='error',error='processing_error',finished=time.time())
 finally:
  if LOW_MEMORY and whisper is not None:whisper=None;trim_memory()
  for n in ('upload','audio.wav','dub.wav','utterance.wav','badge.png','captions.ass'):(folder/n).unlink(missing_ok=True)
  with lock:
   if jobs.get(id,{}).get('status')!='done':shutil.rmtree(folder,ignore_errors=True)

def purge():
 now=time.time()
 for j in list(jobs):
  if now-jobs[j].get('finished',now)>TTL:
   old=jobs.pop(j);shutil.rmtree(old['_folder'],ignore_errors=True)

@app.get('/healthz')
def health():
 ok=(ROOT/'whisper/model.bin').is_file() and all((ROOT/p/'model/model.bin').is_file() for p in ('en_ar','ar_en','en_fr','fr_en'))
 return JSONResponse({'status':'ok' if ok else 'models_missing'},status_code=200 if ok else 503)
@app.get('/v1/capabilities')
def capabilities(r:Request):
 protect(r);return {'languages':LANG,'max_bytes':MAX,'max_seconds':MAX_SECONDS,'poll_seconds':4,'version':'2.1','youtube_import':YOUTUBE}
def reserve():
 folder=pathlib.Path(tempfile.mkdtemp(prefix='video-translate-'))
 try:
  with lock:
   purge()
   if sum(x['status'] in ('uploading','queued','running') for x in jobs.values())>=2:raise HTTPException(429,'busy_try_later',headers={'Retry-After':'10'})
   if len(jobs)>=12:
    oldest=min((k for k,v in jobs.items() if 'finished' in v),key=lambda k:jobs[k]['finished'])
    shutil.rmtree(jobs.pop(oldest)['_folder'],ignore_errors=True)
   job=uuid.uuid4().hex;jobs[job]={'status':'uploading','progress':0,'stage':'upload','_folder':folder}
  return job,folder
 except BaseException:
  shutil.rmtree(folder,ignore_errors=True);raise

@app.post('/v1/jobs/youtube',status_code=202)
async def submit_youtube(request:Request,target:str='ar',mode:str='subs'):
 protect(request)
 if not YOUTUBE:raise HTTPException(503,'youtube_disabled')
 if mode not in ('subs','dub'):raise HTTPException(400,'invalid_mode')
 if target not in LANG:raise HTTPException(400,'unsupported_target')
 try:
  data=bytearray()
  async with asyncio.timeout(10):
   async for chunk in request.stream():
    data.extend(chunk)
    if len(data)>4096:raise ValueError('invalid_youtube_url')
  payload=json.loads(data)
  url=canonical(payload['url'])
  if payload.get('authorized') is not True:raise HTTPException(400,'youtube_permission')
 except (ValueError,TypeError,KeyError,TimeoutError):raise HTTPException(400,'invalid_youtube_url')
 job,folder=reserve()
 write(job,status='queued',stage='waiting');pool.submit(work,job,folder,target,mode,url)
 return {'id':job,'status':'queued'}

@app.post('/v1/jobs',status_code=202)
async def submit(request:Request,target:str='ar',mode:str='subs'):
 protect(request)
 if mode not in ('subs','dub'):raise HTTPException(400,'invalid_mode')
 if target not in LANG:raise HTTPException(400,'unsupported_target')
 if request.headers.get('content-type','').split(';')[0] not in ('application/octet-stream','video/mp4','video/quicktime','video/webm','video/x-matroska'):raise HTTPException(415,'unsupported_content_type')
 try:length=int(request.headers.get('content-length','0'))
 except ValueError:raise HTTPException(400,'invalid_length')
 if length>MAX:raise HTTPException(413,'upload_limit')
 id,folder=reserve()
 try:
  n=0
  async with asyncio.timeout(600):
   with (folder/'upload').open('wb') as f:
    async for chunk in request.stream():
     n+=len(chunk)
     if n>MAX:raise HTTPException(413,'upload_limit')
     f.write(chunk)
  if not n:raise HTTPException(400,'empty_video')
  write(id,status='queued',stage='waiting');pool.submit(work,id,folder,target,mode);return {'id':id,'status':'queued'}
 except BaseException as e:
  shutil.rmtree(folder,ignore_errors=True)
  with lock:jobs.pop(id,None)
  if isinstance(e,TimeoutError):raise HTTPException(408,'upload_timeout') from None
  raise
@app.get('/v1/jobs/{id}')
def read(id:str,r:Request):
 protect(r)
 with lock:
  purge();v=jobs.get(id)
  if v is None:raise HTTPException(404,'job_expired')
  return JSONResponse({k:x for k,x in v.items() if not k.startswith('_')},headers={'Cache-Control':'no-store'})
@app.delete('/v1/jobs/{id}',status_code=204)
def erase(id:str,r:Request):
 protect(r)
 with lock:
  v=jobs.get(id)
  if v and v['status'] in ('done','error'):jobs.pop(id,None);shutil.rmtree(v['_folder'],ignore_errors=True)

@app.get('/v1/jobs/{id}/video')
def video(id:str,r:Request,download:bool=False):
 protect(r)
 with lock:
  purge();v=jobs.get(id)
  if not v or v['status']!='done':raise HTTPException(404,'video_expired')
  path=v['_folder']/'result.mp4'
 return FileResponse(path,media_type='video/mp4',filename='Khaled-Translated.mp4' if download else None,headers={'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'})
app.mount('/',StaticFiles(directory=pathlib.Path(__file__).parent/'web',html=True),name='desktop')
