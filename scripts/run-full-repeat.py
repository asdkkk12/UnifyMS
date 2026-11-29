#!/usr/bin/env python3
"""Repeat only Full using a verified existing calibration, selection and ED scale."""
import argparse,concurrent.futures,datetime,getpass,hashlib,importlib.util,json,os,shutil,subprocess,threading,time
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('four',ROOT/'scripts/run-four-arm-ablation.py');four=importlib.util.module_from_spec(spec);spec.loader.exec_module(four)
def save(p,d):
 t=p.with_suffix('.partial');t.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n');t.replace(p)
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=Path);ap.add_argument('output',type=Path);ap.add_argument('--workers',type=int,default=3);a=ap.parse_args()
 src=a.source.resolve();out=a.output.resolve();assert not out.exists();assert 1<=a.workers<=4
 cal=four.read(src/'experiment/Trainticket/calibration.json');sel=four.read(src/'experiment/Trainticket/selection-jev.json')
 assert four.sha(ROOT/'trainticket.remodel')==cal['inputHash']
 for seed in four.SEEDS:four.validate_saved(src/'arms/full'/('seed-'+str(seed)),'full',seed,src)
 out.mkdir(parents=True)
 for name in ['run-config.json','experiment/Trainticket/calibration.json','experiment/Trainticket/selection-jev.json','shared/Trainticket.remodel','shared/model-snapshot.json','report/ed-calculation.json','report/results.json']:
  target=out/('reference/'+name if name.startswith('report/') else name);target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(src/name,target)
 save(out/'protocol.json',dict(kind='full-only-repeat-v1',source=str(src),sourceImplementationHash=four.source_hash(),seeds=four.SEEDS,selectedConfig=sel['choice'],edBounds=four.read(src/'report/ed-calculation.json')['bounds'],edTarget=1.410338,edPolicy='Freeze original forty-run bounds; no clipping; mean of ten individual distances',changes='No algorithm, parameter, seed or representative-rule changes; fresh real API calls',files={n:four.sha(src/n) for n in ['run-config.json','experiment/Trainticket/calibration.json','experiment/Trainticket/selection-jev.json','report/results.json','report/ed-calculation.json']}))
 logs=out/'logs';logs.mkdir();env=os.environ.copy()
 for name in ['CHATFIRE_API_KEY','TYPESAFE_API_KEY']:
  if not env.get(name):env[name]=getpass.getpass(name+' (hidden): ')
  assert env[name].strip()
 status=dict(status='running',started=datetime.datetime.now().astimezone().isoformat(),arms=['full'],seeds=four.SEEDS,runs=[]);lock=threading.Lock();save(out/'study-status.json',status)
 cp=str(ROOT/'target/classes')+':'+(ROOT/'target/tuning-classpath.txt').read_text().strip()
 def trial(seed):
  start=time.monotonic();print('START full',seed,flush=True)
  with (logs/('full-'+str(seed)+'.log')).open('w') as log:
   r=subprocess.run(['java','-Xmx1536m','-cp',cp,'tuning.FourArmAblationCli',str(out/'run-config.json'),str(out/'experiment/Trainticket/calibration.json'),str(out/'experiment/Trainticket/selection-jev.json'),'full',str(seed)],cwd=ROOT,env=env,stdout=log,stderr=subprocess.STDOUT)
  assert r.returncode==0,'Failed seed '+str(seed)
  d=four.validate_saved(out/'arms/full'/('seed-'+str(seed)),'full',seed,out)
  with lock:
   status['runs'].append(dict(arm='full',seed=seed,status='success',hv=d['hv'],seconds=time.monotonic()-start));save(out/'study-status.json',status)
  print('DONE full',seed,flush=True)
 try:
  with concurrent.futures.ThreadPoolExecutor(max_workers=a.workers) as pool:
   for job in concurrent.futures.as_completed([pool.submit(trial,s) for s in four.SEEDS]):job.result()
  assert len(status['runs'])==10;status['status']='search-complete'
 except BaseException as e:status['status']='failed';status['error']=str(e);raise
 finally:status['finished']=datetime.datetime.now().astimezone().isoformat();save(out/'study-status.json',status)
if __name__=='__main__':main()
