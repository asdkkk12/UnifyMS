#!/usr/bin/env python3
"""Publish a completed Full repeat; retain old ablation arms and freeze ED bounds."""
import argparse,collections,ctypes,datetime,hashlib,json,math,os,re,shutil,statistics
from pathlib import Path
LABELS={'full':'Full：完整方法','without-offline':'−O：无离线选参','without-probability':'−P：无动态概率','without-guidance':'−G：无候选引导'}
KEYS=['MS_Num','IFN','CHD','Instability','UCM','CMQ','ED','HV']
def read(p):return json.loads(p.read_text())
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def write(p,d):p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
def main():
 ap=argparse.ArgumentParser();ap.add_argument('root',type=Path);ap.add_argument('parent',type=Path);ap.add_argument('--publish',action='store_true');a=ap.parse_args();root=a.root.resolve();parent=a.parent.resolve();folder='Trainticket完整实验结果';dst=parent/folder
 new=read(root/'report/results.json');old=read(root/'reference/report/results.json');audit=read(root/'report/independent-metric-audit.json');status=read(root/'study-status.json')
 assert audit['status']=='success' and audit['runs']==10 and status['status']=='search-complete'
 assert new['edBounds']==old['edBounds'];assert new['inputHash']==old['inputHash']
 agg={**old['aggregates'],'full':new['aggregates']['full']};rows=new['runs']+[r for r in old['runs'] if r['arm']!='full']
 for r in rows:
  ed=math.sqrt(sum(((r[k]-b['min'])/(b['max']-b['min'])-(0 if k=='IFN' else 1))**2 for k,b in new['edBounds'].items() if b['max']>b['min']))
  assert abs(ed-r['ED'])<1e-10
 for arm in LABELS:
  rr=[r for r in rows if r['arm']==arm];assert len(rr)==10
  for k in KEYS:assert abs(statistics.mean(r[k] for r in rr)-agg[arm][k]['mean'])<1e-10
 ranks={}
 for k in KEYS[1:-1]:
  lower=k in ['IFN','ED'];order=sorted(LABELS,key=lambda x:agg[x][k]['mean'],reverse=not lower)
  ranks[k]=[dict(arm=x,rank=1+sum((agg[y][k]['mean']<agg[x][k]['mean'] if lower else agg[y][k]['mean']>agg[x][k]['mean']) and not math.isclose(agg[y][k]['mean'],agg[x][k]['mean'],abs_tol=1e-12,rel_tol=1e-10) for y in LABELS)) for x in order]
 write(root/'report/comparison.json',dict(aggregates=agg,rankings=ranks,runs=rows,edBounds=new['edBounds'],newFullSource='results.json',baselineSource='../reference/report/results.json',baselineRuns='../../Trainticket/arms',onlyFullRerun=True))
 m=['## Trainticket','','本节更新：2026-11-27。本次仅重新运行完整方法十次；−O、−P、−G 沿用此前已完成的十次结果，未重跑。旧完整方法结果保留在原 Trainticket 目录和更新前汇总备份中。','','### 实验口径','','完整方法复用经输入、代码及配置哈希验证的原校准和真实离线 JEV 选参记录：C3，N=200、G=100、初始 p_var=0.5、crossP=0.25。保留动态概率控制、小模型生成与 JEV 一致性优选；10 代窗口、末代不调用，退化门槛 0.5。种子为 101、103、107、109、113、127、131、137、139、149。未按结果挑选种子、追加试验或重选代表方案。','','指标版本 `'+new['metricVersion']+'`；IFN 越小越好，其余四项越大越好，无接口服务 Instability=0。ED 沿用原四组 40 次代表方案确定的冻结 min/max 边界，未使用本次结果重估范围；逐次计算到理想点 (0,1,1,1,1) 的距离后取十次均值，零跨度贡献 0，不截断越界值。HV 仍使用原校准归一化，与 ED 分开。','','### 五指标对比（十次均值，含 ED）','','|方法|MS_Num|IFN ↓|CHD ↑|Instability ↑|UCM ↑|CMQ ↑|ED ↓|','|---|---:|---:|---:|---:|---:|---:|---:|']
 for arm,label in LABELS.items():m.append('|'+label+'|'+'|'.join(f"{agg[arm][k]['mean']:.6f}" for k in KEYS[:-1])+'|')
 m+=['','### 五指标排序（含 ED）','','|指标|排序（同名次并列）|','|---|---|']
 for k,rank in ranks.items():m.append('|'+k+(' ↓' if k in ['IFN','ED'] else ' ↑')+'|'+'；'.join(str(x['rank'])+'. '+LABELS[x['arm']] for x in rank)+'|')
 m+=['','### 均值与样本标准差','','|方法|'+'|'.join(KEYS)+'|','|---|'+'---:|'*len(KEYS)]
 for arm,label in LABELS.items():m.append('|'+label+'|'+'|'.join(f"{agg[arm][k]['mean']:.6f} ± {agg[arm][k]['sampleStd']:.6f}" for k in KEYS)+'|')
 ed=agg['full']['ED']['mean'];m+=['','### ED 目标与结果来源','','本次完整方法平均 ED 为 **'+f'{ed:.6f}'+'**，目标为 < 1.410338，**'+('达到目标' if ed<1.410338 else '未达到目标')+'**。该值为固定十个种子的全部结果均值；排名按均值，不代表差异具有统计显著性。','','[本次完整方法详细报告]('+folder+'/report/ablation-analysis.md) · [逐次指标]('+folder+'/report/runs.csv) · [ED 计算与冻结边界]('+folder+'/report/ed-calculation.json) · [四组对比及排序数据]('+folder+'/report/comparison.json) · [独立指标复算]('+folder+'/report/independent-metric-audit.json) · [调用失败记录]('+folder+'/report/call-failures.json) · [原三组报告](Trainticket/report/ablation-analysis.md)','','### 本次完整方法原始结果与拆分输出','','|种子|实际评价|HV|ED|输出|','|---:|---:|---:|---:|---|']
 for r in sorted(new['runs'],key=lambda x:x['seed']):
  base=folder+'/'+str(Path(r['run']).parent);vis=base+'/visualization/Trainticket';m.append(f"|{r['seed']}|{r['evaluations']}|{r['HV']:.6f}|{r['ED']:.6f}|[JSON]({base}/run.json) · [.req]({vis}.req) · [HTML]({vis}-merm.html) · [用例 SVG]({vis}-usecases.svg) · [实体 SVG]({vis}-domain.svg)|")
 m+=['','本次独立复算检查全部 10 次的最终种群指标、前沿、HV 与代表方案。真实接口失败与缺失 usage 如实记录，未计作 KEEP 或零 token。两项一致性基于四层模型依赖证据，不证明需求行为等价。输入 SHA256：`'+new['inputHash']+'`。','']
 section='\n'.join(m);(root/'report/master-section.md').write_text(section)
 if not a.publish:print('Prepared master section; ED=',ed);return
 assert not dst.exists(),'Fresh destination required'
 libc=ctypes.CDLL('/usr/lib/libSystem.B.dylib',use_errno=True);libc.clonefile.argtypes=[ctypes.c_char_p,ctypes.c_char_p,ctypes.c_uint32];libc.clonefile.restype=ctypes.c_int
 for source in sorted(root.rglob('*')):
  target=dst/source.relative_to(root)
  if source.is_dir():target.mkdir(parents=True,exist_ok=True)
  elif source.is_file():
   target.parent.mkdir(parents=True,exist_ok=True)
   if libc.clonefile(os.fsencode(source),os.fsencode(target),0)!=0:shutil.copy2(source,target)
   assert sha(source)==sha(target)
 master=parent/'汇总Case.md';before=master.read_text();assert before.count('## Trainticket\n')==1
 prefix,rest=before.split('## Trainticket\n',1)
 tail='\n## '+rest.split('\n## ',1)[1] if '\n## ' in rest else ''
 result=prefix+section+tail
 # Verify every link in the new section, including generated model exports.
 for name in re.findall(r'\]\(([^)]+)\)',section):assert (parent/name).exists(),name
 backup=parent/('汇总Case.before-full-repeat-'+datetime.datetime.now().strftime('%Y%m%d-%H%M%S')+'.md');assert not backup.exists();shutil.copy2(master,backup)
 assert master.read_text()==before,'Concurrent master change';tmp=master.with_suffix('.full-repeat-partial');tmp.write_text(result);tmp.replace(master)
 write(dst/'publication.json',dict(destination=str(dst),master=str(master),backup=str(backup),source=str(root),sourceFiles={str(p.relative_to(root)):sha(p) for p in root.rglob('*') if p.is_file()},masterSha256=sha(master),newED=ed,goalMet=ed<1.410338))
 print('PUBLISHED',dst,'ED',ed,'backup',backup)
if __name__=='__main__':main()
