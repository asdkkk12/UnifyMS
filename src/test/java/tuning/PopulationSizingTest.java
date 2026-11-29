package tuning;

import GA.*;
import org.junit.jupiter.api.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PopulationSizingTest {
    @BeforeEach void fixture() {
        DiagramParser.numofUC=2; DiagramParser.numofEntity=4;
        DiagramParser.instancegetPostoUC=new HashMap<>();
        DiagramParser.instancegetPostoEntity=new HashMap<>();
        DiagramParser.instancegetUCtoEntity=new HashMap<>();
        DiagramParser.instancegetUCtoOp=new HashMap<>();
        DiagramParser.instancegetOPstoEntity=new HashMap<>();
        for(int i=0;i<2;i++)DiagramParser.instancegetPostoUC.put(i,"u"+i);
        for(int i=0;i<4;i++)DiagramParser.instancegetPostoEntity.put(i,"e"+i);
        DiagramParser.instancegetUCtoEntity.put("u0",set("e0","e1"));
        DiagramParser.instancegetUCtoEntity.put("u1",set("e2"));
        DiagramParser.instancegetUCtoOp.put("u0",set("shared","own"));
        DiagramParser.instancegetUCtoOp.put("u1",set("shared"));
        DiagramParser.instancegetOPstoEntity.put("unused",set());
        DiagramParser.instancegetRelatedEntity=new ArrayList<>();
        DiagramParser.instancegetRelatedEntity.add(new ArrayList<>(Arrays.asList(0,1,1)));
        DiagramParser.instancegetRelatedEntity.add(new ArrayList<>(Arrays.asList(1,2)));
    }
    private static HashSet<String> set(String... values){return new HashSet<>(Arrays.asList(values));}
    @Test void overlappingGroupsAndDistinctCallersFollowPdf() {
        PopulationSizing.Result r=PopulationSizing.calculate();
        assertEquals(2,r.U);assertEquals(4,r.E);assertEquals(2,r.E_eff);assertEquals(3,r.O);
        assertEquals(Arrays.asList(2,0),r.d_g);assertEquals(Integer.valueOf(2),r.c_o.get("shared"));
        assertEquals(Integer.valueOf(0),r.c_o.get("unused"));
        assertEquals(.25,r.S_E,1e-12);assertEquals(1.0/6,r.S_O,1e-12);
        assertEquals(4,r.D);assertEquals(56*(1+.5*.25+.25/6),r.N_raw,1e-12);assertEquals(80,r.N);
    }
    @Test void noSharingNoOperationsAndZeroPlaceholders() {
        DiagramParser.instancegetRelatedEntity=new ArrayList<>(Arrays.asList(new ArrayList<>(Arrays.asList(0,0,0,0))));
        DiagramParser.instancegetUCtoOp.replaceAll((k,v)->set());DiagramParser.instancegetOPstoEntity.clear();
        PopulationSizing.Result r=PopulationSizing.calculate();
        assertEquals(4,r.E_eff);assertEquals(0,r.S_E);assertEquals(0,r.S_O);assertEquals(0,r.O);
    }
    @Test void noEntitiesHaveZeroSharing() {
        DiagramParser.numofEntity=0;DiagramParser.instancegetPostoEntity.clear();
        DiagramParser.instancegetUCtoEntity.replaceAll((k,v)->set());DiagramParser.instancegetRelatedEntity.clear();
        assertEquals(0,PopulationSizing.calculate().S_E);
    }
    @Test void boundsAndCeilingAreExact() {
        assertEquals(80,PopulationSizing.target(79));assertEquals(80,PopulationSizing.target(80));
        assertEquals(100,PopulationSizing.target(80.01));assertEquals(400,PopulationSizing.target(401));
    }
    @Test void knownUncalledOperationsDiluteAverageSharingWithoutAddingDecisions() {
        PopulationSizing.Result before=PopulationSizing.calculate();
        DiagramParser.instancegetOPstoEntity.put("alsoUnused",set());
        PopulationSizing.Result after=PopulationSizing.calculate();
        assertEquals(before.D,after.D);assertEquals(4,after.O);assertEquals(.125,after.S_O,1e-12);
    }
    @Test void sharingChangesTargetAboveTheLowerBoundAndIgnoresSeed() {
        DiagramParser.numofUC=10;DiagramParser.instancegetRelatedEntity.clear();
        DiagramParser.instancegetOPstoEntity.clear();
        for(int u=0;u<10;u++) {
            String name="u"+u;DiagramParser.instancegetPostoUC.put(u,name);
            DiagramParser.instancegetUCtoEntity.put(name,set());DiagramParser.instancegetUCtoOp.put(name,set());
        }
        assertEquals(100,PopulationSizing.calculate().N);
        DiagramParser.instancegetUCtoEntity.replaceAll((k,v)->set("e0"));
        DiagramParser.instancegetUCtoOp.replaceAll((k,v)->set("shared"));
        PopulationSizing.Result shared=PopulationSizing.calculate();
        assertEquals(128.4,shared.N_raw,1e-12);assertEquals(140,shared.N);
        SearchRandom.seed(11);assertEquals(shared.N,PopulationSizing.calculate().N);
        SearchRandom.seed(103);assertEquals(shared.N,PopulationSizing.calculate().N);
    }
    @Test void budgetAndValidationUseEffectiveSizeRatherThanNominalTemplate() {
        RunConfig c=new RunConfig("auto",0,1,.7,.5);c.evaluationBudget=320;
        assertDoesNotThrow(c::validate);c.resolvePopulationSize();assertEquals(80,c.populationSize);
        c.evaluationBudget=319;assertThrows(IllegalArgumentException.class,c::resolvePopulationSize);
    }
    @Test void experimentPoliciesKeepFiveFactorsDefaultAndFixedModeExplicit() {
        ExperimentConfig c=new ExperimentConfig();ExperimentConfig.SystemInput input=new ExperimentConfig.SystemInput();
        input.id="fixture";input.input="fixture.remodel";c.systems.add(input);
        c.candidates.forEach(run->run.populationSize=0);assertDoesNotThrow(c::validate);
        for(RunConfig run:c.candidates){run.resolvePopulationSize();assertEquals(80,run.populationSize);}
        c.populationSizing="legacy-fixed";assertThrows(IllegalArgumentException.class,c::validate);
    }
    @Test void invalidReferencesAreRejected() {
        DiagramParser.instancegetRelatedEntity.get(0).add(4);
        assertThrows(IllegalArgumentException.class,PopulationSizing::calculate);
        DiagramParser.instancegetRelatedEntity.clear();DiagramParser.instancegetUCtoEntity.get("u0").add("missing");
        assertThrows(IllegalArgumentException.class,PopulationSizing::calculate);
    }
    @Test void actualModelRunUsesFormulaAndLegacyRemainsExplicit()throws Exception {
        ModelLoader.load(Paths.get("cocome.remodel"));
        RunConfig c=new RunConfig("smoke",6,1,.7,.5);
        int expected=PopulationSizing.calculate().N;
        RunResult r=new SearchRunner().run(c);
        assertEquals(expected,r.populationSize);assertEquals(expected,r.config.populationSize);
        assertEquals(4L*expected,r.evaluations);assertEquals(expected,r.populationSizing.N);
        c.populationSizing="legacy-fixed";c.populationSize=6;
        RunResult legacy=new SearchRunner().run(c);
        assertEquals(6,legacy.populationSize);assertEquals(24,legacy.evaluations);
    }
}
