import json, os, pathlib, tempfile, urllib.request, zipfile
ROOT=pathlib.Path(os.environ.get('MODEL_DIR',pathlib.Path(__file__).parent/'models'))
REV='d90ca5fe260221311c53c58e660288d3deb8d356'
MODELS=json.loads((pathlib.Path(__file__).parent/'routes.json').read_text())['models']
def get(url,p):
 p.parent.mkdir(parents=True,exist_ok=True)
 if not p.exists():
  tmp=p.with_suffix(p.suffix+'.part'); req=urllib.request.Request(url,headers={'User-Agent':'KhaledVideoTranslator/1.0'});
  with urllib.request.urlopen(req,timeout=120) as r, tmp.open('wb') as f:
   import shutil; shutil.copyfileobj(r,f)
  tmp.replace(p)
def ensure(pair):
  folder=ROOT/pair
  if (folder/'.ready').exists():return folder
  with tempfile.TemporaryDirectory() as d:
   z=pathlib.Path(d)/'model.zip';get(MODELS[pair],z)
   with zipfile.ZipFile(z) as f:
    for item in f.namelist():
     q=pathlib.PurePosixPath(item); rel=pathlib.Path(*q.parts[1:]);
     if len(q.parts)<2 or '..' in q.parts or q.is_absolute() or item.endswith('/'): continue
     if rel.name not in ('sentencepiece.model','bpe.model') and rel.parts[0]!='model':continue
     dst=folder/rel;dst.parent.mkdir(parents=True,exist_ok=True);dst.write_bytes(f.read(item))
  assert (folder/'sentencepiece.model').exists() and (folder/'model/model.bin').exists(),pair
  (folder/'.ready').touch(); print(pair,flush=True)

  return folder
if __name__=='__main__':
 for name in ['config.json','model.bin','tokenizer.json','vocabulary.txt']:
  get(f'https://huggingface.co/Systran/faster-whisper-tiny/resolve/{REV}/{name}',ROOT/'whisper'/name)
 for pair in ('en_ar','ar_en','en_fr','fr_en'):ensure(pair)
