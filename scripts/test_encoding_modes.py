"""Operation layout export and offline, localhost-only end-to-end smoke tests."""
import copy
import json
import os
import subprocess
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from merm_model import digest, export_req, parse_req, project_usecases, write_json
from merm_view import render_svg, render_html

ROOT = Path(__file__).resolve().parents[1]


class EncodingExportTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.source = self.root/'fixture.remodel'
        self.source.write_text('Entity e0 {\nid : Integer\n}\nEntity e1 {\nid : Integer\n}\n')
        self.snapshot = self.root/'snapshot.json'
        self.runpath = self.root/'run.json'
        ops = ['a', 'b', 'c', 'd', 'z']
        layout = dict(chromosomeMode='operation-class', layoutVersion='functional-class-layout-v1',
                      useCaseProjection='majority-operations-stable-operation-tie-v1', functionalNames=ops,
                      geneOrder=['operation:'+str(i) for i in range(5)]+['entity:0','entity:1'], entityOffset=5)
        self.snap = dict(layout, inputHash=digest(self.source), useCaseNames={'0':'u0','1':'u1','2':'u2'},
                         entityNames={'0':'e0','1':'e1'}, actors={'actor':['u0','u1','u2']},
                         useCaseOperations={'u0':['a','b','c'],'u1':['c','d'],'u2':['a','b']},
                         operationEntities={'a':['e0'],'b':['e1'],'c':['e0'],'d':['e1'],'z':['e0']},
                         functionalEntityMatrix=[[1,0],[0,1],[1,0],[0,1],[1,0]],
                         useCaseEntityMatrix=[[1,1]]*3,entityRelationMatrix=[[0,0],[0,0]])
        services = [dict(id=0,operations=['a','d'],useCases=['u2'],entities=['e0'],requiredEntityInterfaces=['e1'],providedEntityInterfaces=['e0']),
                    dict(id=1,operations=['b','c'],useCases=['u0','u1'],entities=['e1'],requiredEntityInterfaces=['e0'],providedEntityInterfaces=['e1']),
                    dict(id=2,operations=['z'],useCases=[],entities=[],requiredEntityInterfaces=['e0'],providedEntityInterfaces=[])]
        self.run = dict(run=dict(inputHash=digest(self.source),config=dict(chromosomeMode='operation-class',id='C0',seed=101),taskKey='fixture',structure=layout),
                        representative=dict(valid=True,chromosome=[0,1,1,0,2,0,1],services=services,serviceCount=3))

    def tearDown(self):
        self.tmp.cleanup()

    def export(self):
        write_json(self.snapshot,self.snap);write_json(self.runpath,self.run)
        return export_req(self.runpath,self.source,self.snapshot,self.root/'fixture.req')

    def test_projection_matches_majority_and_stable_ties(self):
        args=(['u0','u1','u2'],self.snap['useCaseOperations'],self.snap['functionalNames'])
        self.assertEqual(project_usecases(*args,[0,1,1,0,2,0,1]),[1,1,0])
        self.assertEqual(project_usecases(*args,[2,0,0,2,1,2,0]),[0,0,2])

    def test_actual_operations_export_once_and_trace_back_to_original_usecases(self):
        req=self.export();model=parse_req(req)
        self.assertFalse([d for d in model['diagnostics'] if d['severity']=='error'])
        self.assertEqual(model['metadata']['chromosomeMode'],'operation-class')
        interfaces=[n for n in model['nodes'] if n['kind']=='userinterface' and n['name']=='UserInterface']
        actual={n['service']:[op['name'] for op in n['operations']] for n in interfaces}
        self.assertEqual(actual,{'service-0':['a()','d()'],'service-1':['b()','c()'],'service-2':['z()']})
        self.assertEqual(json.loads(interfaces[2]['operations'][0]['attributes']['originalUseCases']),[])
        uc=next(n for n in model['nodes'] if n['kind']=='uc' and n['name']=='u0')
        self.assertEqual(json.loads(uc['source']['attributes']['operationServices']),dict(a=0,b=1,c=1))
        usecases,_=render_svg(model,'usecases');domain,_=render_svg(model,'domain')
        self.assertIn('z()',domain);self.assertIn('operationServices',render_html(model,usecases,domain))

    def test_rejects_mode_layout_projection_and_interface_mismatch(self):
        original=copy.deepcopy(self.run)
        changes=[lambda r:r['run']['config'].update(chromosomeMode='usecase-class'),
                 lambda r:r['run']['structure'].update(entityOffset=3),
                 lambda r:r['representative']['services'][0].update(useCases=['u0']),
                 lambda r:r['representative']['services'][2].update(requiredEntityInterfaces=[])]
        for change in changes:
            self.run=copy.deepcopy(original);change(self.run)
            with self.assertRaises(ValueError):self.export()


class EncodingPipelineTests(unittest.TestCase):
    def test_both_modes_from_cli_through_mock_guidance_report_and_merm(self):
        if not (ROOT/'target/tuning-classpath.txt').exists():
            self.skipTest('Run Maven compile and build-classpath first')
        counts={'generation':0,'choice':0}
        class Handler(BaseHTTPRequestHandler):
            def log_message(self,*args):pass
            def do_POST(self):
                request=json.loads(self.rfile.read(int(self.headers['Content-Length'])))
                if self.path.endswith('/chat/completions'):
                    counts['generation']+=1
                    task=json.loads(request['messages'][1]['content']);base=copy.deepcopy(task['diagnostic']['base']);base.pop('serviceCount');base['id']='local-proposal'
                    # A real complete mapping, evaluated and gated by Java (never fake scores).
                    for key in sorted(base['entities']):
                        if len(set(base['entities'].values()))>1:
                            base['entities'][key]=(base['entities'][key]+1)%task['diagnostic']['base']['serviceCount'];break
                    body=dict(model=request['model'],choices=[dict(finish_reason='stop',message=dict(content=json.dumps(dict(candidates=[base]))))])
                else:
                    counts['choice']+=1
                    body=dict(model=request['model'],answers=dict(configuration=dict(type='choice',choice='KEEP')))
                data=json.dumps(body).encode();self.send_response(200);self.send_header('Content-Length',str(len(data)));self.end_headers();self.wfile.write(data)
        server=ThreadingHTTPServer(('127.0.0.1',0),Handler);thread=threading.Thread(target=server.serve_forever,daemon=True);thread.start()
        try:
            with tempfile.TemporaryDirectory() as directory:
                directory=Path(directory);candidate=directory/'candidates.json'
                write_json(candidate,dict(candidates=[dict(id='C'+str(i),populationSize=12,generations=11,crossoverProbability=.7,crossP=.5) for i in range(6)]))
                guidance=directory/'guidance.json';endpoint='http://127.0.0.1:'+str(server.server_port)
                write_json(guidance,dict(mode='jev',targetMetric='IFN',maxTasks=1,maxSelected=1,
                                        generator=dict(baseUrl=endpoint,model='local-fixed',apiKeyEnv='UNIFYMS_TEST_KEY')))
                env=dict(os.environ,UNIFYMS_TEST_KEY='local-fixture',TYPESAFE_API_KEY='local-fixture')
                for mode in ('usecase-class','operation-class'):
                    output=directory/mode
                    command=[sys.executable,str(ROOT/'scripts/run-case.py'),'run','--input',str(ROOT/'cocome.remodel'),'--case','Fixture',
                             '--output',str(output),'--profile','smoke','--candidate-config',str(candidate),'--selector','mock',
                             '--control','off','--guidance','jev','--guidance-config',str(guidance),'--target-metric','CMQ',
                             '--chromosome-mode',mode,'--endpoint',endpoint,'--model','local-fixed','--test-seeds','101','--skip-build']
                    result=subprocess.run(command,cwd=ROOT,env=env,capture_output=True,text=True,timeout=180)
                    errors='\n'.join(p.read_text()[-4000:] for p in (output/'logs').glob('*.log')) if result.returncode else ''
                    self.assertEqual(result.returncode,0,result.stderr+errors)
                    self.assertEqual(json.loads((output/'pipeline-status.json').read_text())['status'],'success')
                    summary=json.loads((output/'summary.json').read_text())
                    self.assertEqual(summary['chromosomeMode'],mode);self.assertEqual(summary['targetMetricPolicies'],['CMQ'])
                    req=output/'visualizations/seed-101/cocome.req';model=parse_req(req)
                    self.assertFalse([d for d in model['diagnostics'] if d['severity']=='error'])
                    self.assertTrue((req.parent/'cocome-merm.html').exists())
                    config=json.loads((output/'run-config.json').read_text());self.assertEqual(config['guidance']['targetMetric'],'CMQ')
                    windows=list((output/'experiment').rglob('window-0010.json'));self.assertEqual(len(windows),1)
                    self.assertEqual(json.loads(windows[0].read_text())['selectedMetric'],'CMQ')
                self.assertGreaterEqual(counts['generation'],2)
        finally:
            server.shutdown();server.server_close();thread.join()


if __name__=='__main__':unittest.main()
