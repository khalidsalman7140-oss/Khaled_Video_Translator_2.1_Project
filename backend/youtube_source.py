import pathlib, re, subprocess, json, sys, os
from urllib.parse import urlsplit,parse_qs

def canonical(raw):
 try:
  u=urlsplit(raw.strip()); host=(u.hostname or '').lower(); parts=u.path.strip('/').split('/')
  if u.scheme!='https' or u.username or u.password or u.port or len(raw)>1000: raise ValueError()
  if host=='youtu.be' and len(parts)==1: vid=parts[0]
  elif host in ('youtube.com','www.youtube.com','m.youtube.com'):
   if parts==['watch']: vid=parse_qs(u.query).get('v',[''])[0]
   elif len(parts)==2 and parts[0] in ('shorts','live','embed'): vid=parts[1]
   else: raise ValueError()
  else: raise ValueError()
  if not re.fullmatch(r'[A-Za-z0-9_-]{11}',vid): raise ValueError()
  return 'https://www.youtube.com/watch?v='+vid
 except (TypeError,ValueError,AttributeError): raise ValueError('invalid_youtube_url') from None

def fetch(url,folder,max_bytes,max_seconds):
 cli=[sys.executable,'-m','yt_dlp','--ignore-config','--no-playlist','--no-cache-dir','--socket-timeout','18','--retries','1','--fragment-retries','1','--no-progress','--no-warnings','--js-runtimes','node']
 def call(args,timeout):
  try:p=subprocess.run(cli+args+['--',url],cwd=folder,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,timeout=timeout)
  except subprocess.TimeoutExpired:raise ValueError('youtube_timeout') from None
  if p.returncode:
   import logging;logging.getLogger('video').warning('YouTube extractor failed: %s',p.stderr[-500:]);raise ValueError('youtube_unavailable')
  return p.stdout
 info=json.loads(call(['--skip-download','--dump-single-json'],60))
 if info.get('is_live') or info.get('live_status') in ('is_live','is_upcoming') or not info.get('duration'):raise ValueError('youtube_live_unsupported')
 if info['duration']>max_seconds:raise ValueError('duration_limit')
 call(['-f','bv*[height<=480][ext=mp4]+ba[ext=m4a]/b[height<=480][ext=mp4]/b[height<=480]','--max-filesize',str(max_bytes),'--merge-output-format','mp4','-o','import.%(ext)s'],120)
 files=[p for p in folder.glob('import.*') if p.suffix in ('.mp4','.webm','.mkv') and p.is_file()]
 if len(files)!=1:raise ValueError('youtube_unavailable')
 if files[0].stat().st_size>max_bytes:raise ValueError('upload_limit')
 files[0].replace(folder/'upload')
