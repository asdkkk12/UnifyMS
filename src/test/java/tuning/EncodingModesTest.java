package tuning;

import GA.*;
import Evaluation.PaperMetrics;
import com.alibaba.fastjson2.*;
import com.debacharya.nsgaii.Service;
import com.debacharya.nsgaii.datastructure.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class EncodingModesTest {
    @TempDir Path temp;
    @BeforeEach void model(){
        DiagramParser.numofUC=3;DiagramParser.numofEntity=2;
        DiagramParser.instancegetPostoUC=new HashMap<>();DiagramParser.instancegetUCPos=new HashMap<>();
        for(int u=0;u<3;u++){DiagramParser.instancegetPostoUC.put(u,"u"+u);DiagramParser.instancegetUCPos.put("u"+u,u);}
        DiagramParser.instancegetPostoEntity=new HashMap<>();DiagramParser.instancegetEntityPos=new HashMap<>();
        for(int e=0;e<2;e++){DiagramParser.instancegetPostoEntity.put(e,"e"+e);DiagramParser.instancegetEntityPos.put("e"+e,e);}
        DiagramParser.instancegetUCtoOp=new HashMap<>();
        DiagramParser.instancegetUCtoOp.put("u0",set("a","b","c"));DiagramParser.instancegetUCtoOp.put("u1",set("c","d"));DiagramParser.instancegetUCtoOp.put("u2",set("a","b"));
        DiagramParser.instancegetOPstoEntity=new HashMap<>();
        for(String op:Arrays.asList("a","c","z"))DiagramParser.instancegetOPstoEntity.put(op,set("e0"));
        for(String op:Arrays.asList("b","d"))DiagramParser.instancegetOPstoEntity.put(op,set("e1"));
        DiagramParser.instancegetUCtoE=new ArrayList<>(Arrays.asList(new double[]{1,1},new double[]{1,1},new double[]{1,1}));
        DiagramParser.instancegetEtoE=new ArrayList<>(Arrays.asList(new double[]{0,0},new double[]{0,0}));
        DiagramParser.instancegetRelatedEntity=new ArrayList<>();
        DiagramParser.instancegetActortoUC=new HashMap<>();DiagramParser.instancegetActortoUC.put("actor",set("u0","u1","u2"));
        ChromosomeLayout.configure(ChromosomeLayout.OPERATION);
        Map<String,Set<String>> attrs=new HashMap<>();attrs.put("e0",set("id"));attrs.put("e1",set("id"));
        PaperMetrics.initialize(attrs,set(PaperMetrics.pair("u0","u1")));
    }
    @AfterEach void reset(){ChromosomeLayout.configure(ChromosomeLayout.USECASE);}
    private static HashSet<String> set(String... names){return new HashSet<>(Arrays.asList(names));}
    private RunResult.SolutionRecord evaluate(int... genes){Chromosome c=SearchRunner.chromosome(genes);Service.calculateObjectiveValues(c,SearchRunner.objectives());return SearchRunner.record(c);}
    private RunConfig config(){RunConfig c=new RunConfig("C0",12,11,.7,.5);c.populationSizing="legacy-fixed";c.chromosomeMode=ChromosomeLayout.OPERATION;return c;}
    private Quality.Normalization norm(){Quality.Normalization n=new Quality.Normalization();Arrays.fill(n.max,10);return n;}
    @Test void uniqueOperationsMajorityStableTieAndActualMetrics(){
        ChromosomeLayout l=ChromosomeLayout.current();assertEquals(Arrays.asList("a","b","c","d","z"),l.names);assertEquals(7,l.length());
        int[] genes={0,1,1,0,2,0,1};assertArrayEquals(new int[]{1,1,0},l.projectUseCases(genes));
        // Label permutation must not change the semantic tie-break.
        assertArrayEquals(new int[]{0,0,2},l.projectUseCases(new int[]{2,0,0,2,1,2,0}));
        RunResult.SolutionRecord r=evaluate(genes);
        assertArrayEquals(new double[]{1.6667,0,-1,.3333,.3},r.metrics,1e-4);
        assertEquals(Collections.emptyList(),r.services.get(2).get("useCases"));assertEquals(Arrays.asList("z"),r.services.get(2).get("operations"));
        assertEquals(Arrays.asList("e0"),r.services.get(2).get("requiredEntityInterfaces"));
    }
    @Test void completeOperationCandidateAndOrphanDependencyChecks(){
        RunResult.SolutionRecord base=evaluate(0,1,1,0,2,0,1);GuidanceEvidence model=new GuidanceEvidence("fixture");
        JSONObject p=model.mapping(base);assertTrue(p.containsKey("operations"));assertFalse(p.containsKey("useCases"));p.remove("serviceCount");p.put("id","p1");assertArrayEquals(base.chromosome,model.compile(p,base));
        p.getJSONObject("operations").remove("operation:4");assertThrows(IllegalArgumentException.class,()->model.compile(p,base));
        JSONObject c=model.consistency(base);assertFalse(c.getBooleanValue("deterministicError"));assertEquals(5,c.getJSONArray("operationEntity").size());
        assertTrue(GuidanceEvidence.generationInstructions().contains("majority-operation"));
    }
    @Test void forcedGroupsAndFunctionalServiceValidity(){
        DiagramParser.instancegetRelatedEntity.add(new ArrayList<>(Arrays.asList(0,1)));
        assertFalse(SearchRunner.valid(new int[]{0,1,0,1,0,0,1}));assertTrue(SearchRunner.valid(new int[]{0,1,0,1,0,0,0}));
        assertFalse(SearchRunner.valid(new int[]{0,0,0,0,0,0,1}));
        RunResult r=new SearchRunner().run(config());for(RunResult.SolutionRecord point:r.population)assertTrue(SearchRunner.valid(point.chromosome));
    }
    @Test void operationModeRejectsUnprojectableUseCase(){
        DiagramParser.instancegetUCtoOp.put("u2",set());ChromosomeLayout.configure(ChromosomeLayout.USECASE);
        IllegalArgumentException error=assertThrows(IllegalArgumentException.class,()->ChromosomeLayout.configure(ChromosomeLayout.OPERATION));assertTrue(error.getMessage().contains("u2"));
    }
    @Test void fixedMetricOverridesAutomaticIncludingZeroSpan()throws Exception{
        RunResult.SolutionRecord b=evaluate(0,1,1,0,2,0,1);Chromosome c=SearchRunner.chromosome(b.chromosome);Service.calculateObjectiveValues(c,SearchRunner.objectives());
        Quality.Normalization n=norm();Arrays.fill(n.max,0);Collections.fill(n.zeroSpan,true);
        for(String metric:GuidanceEvidence.METRICS){
            GuidanceOptions o=new GuidanceOptions();o.mode="numeric";o.targetMetric=metric;
            Path directory=temp.resolve(metric);GuidanceSession guide=new GuidanceSession(o,n,config(),directory,new JSONObject(),new GuidanceEvidence("fixture"),t->{JSONObject a=new JSONObject();a.put("status","failed");return a;},null);
            guide.afterSelection(10,new Population(Arrays.asList(c)),this::evaluate);guide.finish();JSONObject w=FilesIO.object(directory.resolve("window-0010.json"));
            assertEquals(metric,w.getString("selectedMetric"));assertNull(w.get("automaticallySelectedMetric"));assertNotNull(w.get("skipReason"));
        }
        GuidanceOptions invalid=new GuidanceOptions();invalid.targetMetric="unknown";assertThrows(IllegalArgumentException.class,invalid::validate);
    }
    @Test void layoutBindingsRejectModesVersionsAndGeneOrders(){
        ChromosomeLayout layout=ChromosomeLayout.current();JSONObject bound=JSON.parseObject(JSON.toJSONString(layout.metadata()));
        assertDoesNotThrow(()->layout.requireCompatible(bound));
        for(String key:Arrays.asList("chromosomeMode","layoutVersion","useCaseProjection","geneOrder","entityOffset")) {
            JSONObject changed=JSON.parseObject(bound.toJSONString());changed.remove(key);
            assertThrows(IllegalArgumentException.class,()->layout.requireCompatible(changed));
        }
        assertThrows(IllegalArgumentException.class,()->ChromosomeLayout.configure("unknown"));
    }
    @Test void noOperationsAreRejected(){
        ChromosomeLayout.configure(ChromosomeLayout.USECASE);DiagramParser.instancegetUCtoOp.clear();DiagramParser.instancegetOPstoEntity.clear();
        assertThrows(IllegalArgumentException.class,()->ChromosomeLayout.configure(ChromosomeLayout.OPERATION));
    }
    @Test void externalCandidateModeMismatchIsRejectedBeforeEvaluation()throws Exception{
        JSONObject submission=new JSONObject();submission.put("method","fixture");submission.put("kind","tool");submission.put("inputHash","fixture");submission.put("metricVersion",SearchRunner.METRICS);
        Path file=temp.resolve("submission.json");FilesIO.write(file,submission);JSONObject calibration=new JSONObject();calibration.put("chromosomeMode",ChromosomeLayout.OPERATION);
        IllegalArgumentException error=assertThrows(IllegalArgumentException.class,()->ExternalResults.importFile(file,temp,calibration,null,"fixture"));
        assertTrue(error.getMessage().contains("mode mismatch"));
    }
    @Test void actualImprovementSelectionAndReplayBinding()throws Exception{
        RunResult.SolutionRecord base=evaluate(0,0,1,1,1,0,1),better=evaluate(0,1,0,1,0,0,1);
        assertTrue(better.metrics[0]<base.metrics[0]);GuidanceEvidence m=new GuidanceEvidence("fixture");
        JSONObject proposal=m.mapping(better);proposal.remove("serviceCount");proposal.put("baseId",GuidanceEvidence.baseId(base));proposal.put("id","better");
        GuidanceOptions o=new GuidanceOptions();o.mode="jev";o.targetMetric="IFN";o.lossTolerance=10;o.maxTasks=1;o.maxSelected=1;
        GuidanceSession.Generator generator=t->{JSONObject a=new JSONObject();a.put("status","success");a.put("candidates",Arrays.asList(proposal));return a;};
        GuidanceSession.Chooser chooser=e->{JSONObject packed=CompactGuidanceChoice.pack(e);assertTrue(packed.containsKey("encodingLayout"));JSONObject a=new JSONObject();a.put("status","success");a.put("choice","candidate-1");return a;};
        Chromosome parent=SearchRunner.chromosome(base.chromosome);Service.calculateObjectiveValues(parent,SearchRunner.objectives());Population population=new Population(Arrays.asList(parent));
        GuidanceSession session=new GuidanceSession(o,norm(),config(),temp.resolve("actual"),new JSONObject(),m,generator,chooser);
        List<int[]> selected=session.afterSelection(10,population,this::evaluate);assertEquals(1,selected.size());assertArrayEquals(better.chromosome,selected.get(0));session.finish();
        GuidanceOptions replay=JSON.parseObject(JSON.toJSONString(o),GuidanceOptions.class);replay.mode="replay";replay.replayFile=temp.resolve("actual/guidance-windows.jsonl").toString();
        GuidanceSession repeated=new GuidanceSession(replay,norm(),config(),temp.resolve("replay"),new JSONObject(),m,null,null);assertArrayEquals(selected.get(0),repeated.afterSelection(10,population,this::evaluate).get(0));repeated.finish();
        replay.targetMetric="CHD";GuidanceSession changed=new GuidanceSession(replay,norm(),config(),temp.resolve("changed"),new JSONObject(),m,null,null);assertThrows(IllegalStateException.class,()->changed.afterSelection(10,population,this::evaluate));
    }
}
