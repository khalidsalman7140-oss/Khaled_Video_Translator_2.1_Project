"""Exercise a running translator using a real local video. Python 3.12, stdlib only.
Usage: python smoke.py INPUT.mp4 OUTPUT.mp4 --target ar --mode dub
"""
import argparse, json, pathlib, shutil, time, urllib.request

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('video',type=pathlib.Path);p.add_argument('output',type=pathlib.Path)
p.add_argument('--origin',default='http://127.0.0.1:8000');p.add_argument('--target',default='ar');p.add_argument('--mode',choices=('subs','dub'),default='dub')
a=p.parse_args();base=a.origin.rstrip('/')
def get(path):
 with urllib.request.urlopen(base+path,timeout=90) as r:return json.load(r)
cap=get('/v1/capabilities');assert a.target in cap['languages'];assert a.video.stat().st_size<=cap['max_bytes']
with a.video.open('rb') as f:
 request=urllib.request.Request(base+f'/v1/jobs?target={a.target}&mode={a.mode}',data=f,headers={'Content-Type':'application/octet-stream','Content-Length':str(a.video.stat().st_size)},method='POST')
 with urllib.request.urlopen(request,timeout=300) as r:assert r.status==202;j=json.load(r)
path='/v1/jobs/'+j['id'];start=time.monotonic()
while time.monotonic()-start<3600:
 q=get(path); print(q['status'],q.get('stage'),q['progress'],flush=True)
 if q['status']=='error':raise RuntimeError(q['error'])
 if q['status']=='done':
  result=q['result']; assert result['target']==a.target and result['segments'] and result['video']==path+'/video'
  assert all(s['translation'] and s['end_ms']>s['start_ms'] for s in result['segments'])
  with urllib.request.urlopen(base+result['video'],timeout=90) as r,a.output.open('wb') as f:
   assert r.headers.get_content_type()=='video/mp4';shutil.copyfileobj(r,f)
  print(json.dumps({'source':result['source'],'target':result['target'],'duration_ms':result['duration_ms'],'segments':len(result['segments']),'seconds':round(time.monotonic()-start,2)},ensure_ascii=False));break
 time.sleep(3)
else:raise TimeoutError('job did not finish')
