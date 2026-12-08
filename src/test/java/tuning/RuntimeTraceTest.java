package tuning;
import com.alibaba.fastjson2.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RuntimeTraceTest {
    @TempDir Path temp;
    RunResult.SolutionRecord point(int[] genes,double a,double b){RunResult.SolutionRecord r=new RunResult.SolutionRecord();r.chromosome=genes;r.objectives=new double[]{-a,-b,0,0,0};return r;}
    Quality.Normalization unit(){Quality.Normalization n=new Quality.Normalization();Arrays.fill(n.max,1);Arrays.fill(n.reference,1);return n;}
    @Test void orderedContributionsReconcileAndAccountForDuplicateGuideGenotypes(){
        RunResult.SolutionRecord p=point(new int[]{0,0,0},.2,.8),ordinary=point(new int[]{0,0,1},.8,.3),guide=point(new int[]{0,1,0},.1,.1);
        JSONObject a=RuntimeTrace.account(Arrays.asList(p),Arrays.asList(ordinary,guide),Arrays.asList(p,ordinary),Arrays.asList(guide.chromosome),unit());
        assertEquals(.16,a.getDoubleValue("parentHv"),1e-12);assertEquals(.10,a.getDoubleValue("ordinaryCoverageGain"),1e-12);
        assertTrue(a.getDoubleValue("guideMarginalCoverage")>0);assertTrue(a.getDoubleValue("selectionTruncationDelta")<0);
        assertEquals(a.getDoubleValue("selectedDelta"),a.getDoubleValue("ordinaryCoverageGain")+a.getDoubleValue("guideMarginalCoverage")+a.getDoubleValue("selectionTruncationDelta"),1e-12);
        JSONObject duplicate=RuntimeTrace.account(Arrays.asList(p),Arrays.asList(guide,guide),Arrays.asList(guide),Arrays.asList(guide.chromosome),unit());
        assertEquals(0,duplicate.getDoubleValue("guideMarginalCoverage"),1e-12);
        assertThrows(IllegalStateException.class,()->RuntimeTrace.account(Arrays.asList(p),Arrays.asList(ordinary),Arrays.asList(p),Arrays.asList(guide.chromosome),unit()));
    }
    @Test void tracingPreservesSearchAndSerializesEveryGeneration()throws Exception {
        ModelLoader.load(Paths.get("cocome.remodel"));RunConfig c=new RunConfig("trace",20,12,.5,.25);c.populationSizing="legacy-fixed";c.seed=101;
        OnlineControlOptions o=new OnlineControlOptions();o.monitor=true;Quality.Normalization n=unit();n.max[0]=30;
        RunResult plain=new SearchRunner().run(c,new OnlineControlSession(o,n,c,temp.resolve("plain"),new JSONObject(),null));
        String before=System.getProperty("unifyms.runtimeTrace");RunResult traced;
        try{System.setProperty("unifyms.runtimeTrace","true");traced=new SearchRunner().run(c,new OnlineControlSession(o,n,c,temp.resolve("trace"),new JSONObject(),null));}
        finally{if(before==null)System.clearProperty("unifyms.runtimeTrace");else System.setProperty("unifyms.runtimeTrace",before);}
        assertEquals(JSON.toJSONString(plain.population),JSON.toJSONString(traced.population));assertEquals(plain.evaluations,traced.evaluations);
        List<String> lines=Files.readAllLines(temp.resolve("trace/runtime-populations.jsonl"));assertEquals(12,lines.size());
        List<String> observer=Files.readAllLines(temp.resolve("trace/generation-stats.jsonl"));
        for(int i=0;i<lines.size();i++){JSONObject a=JSON.parseObject(lines.get(i));assertEquals(i+1,a.getIntValue("generation"));for(String stage:Arrays.asList("parent","offspring","selected"))assertEquals(20,a.getJSONObject(stage).getJSONArray("members").size());JSONObject observation=JSON.parseObject(observer.get(i));assertEquals(observation.getDoubleValue("parentHv"),a.getDoubleValue("parentHv"),1e-10);assertEquals(observation.getDoubleValue("unionHv"),a.getDoubleValue("unionHv"),1e-10);if(i>0)assertEquals(JSON.parseObject(lines.get(i-1)).getDoubleValue("selectedHv"),a.getDoubleValue("parentHv"),1e-10);assertEquals(a.getDoubleValue("selectedDelta"),a.getDoubleValue("ordinaryCoverageGain")+a.getDoubleValue("guideMarginalCoverage")+a.getDoubleValue("selectionTruncationDelta"),1e-10);}
        JSONObject last=JSON.parseObject(lines.get(11));assertEquals(Quality.hv(traced.front,n),last.getDoubleValue("selectedHv"),1e-12);
        assertTrue(OnlineControlSession.auditComplete((JSONObject)traced.onlineControl));
    }
}
