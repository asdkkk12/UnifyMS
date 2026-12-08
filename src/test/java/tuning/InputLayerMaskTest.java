package tuning;

import GA.*;
import Evaluation.PaperMetrics;
import com.alibaba.fastjson2.*;
import org.junit.jupiter.api.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InputLayerMaskTest {
    @BeforeEach void load()throws Exception{ModelLoader.load(Paths.get("cocome.remodel"));}
    private static boolean zero(ArrayList<double[]> matrix){for(double[] row:matrix)for(double v:row)if(v!=0)return false;return true;}
    @Test void useCaseMaskRemovesNamesAndAllIncidentAndDerivedInformation() {
        int u=DiagramParser.numofUC,e=DiagramParser.numofEntity;
        JSONObject evidence=InputLayerMask.apply("without-usecases");
        assertEquals(u,DiagramParser.numofUC);assertEquals(e,DiagramParser.numofEntity);
        assertTrue(DiagramParser.instancegetPostoUC.values().stream().allMatch(n->n.startsWith("anonymous_uc_")));
        assertTrue(DiagramParser.instancegetActortoUC.isEmpty());assertTrue(DiagramParser.instancegetUCtoOp.values().stream().allMatch(Set::isEmpty));
        assertTrue(zero(DiagramParser.instancegetUCtoE));assertTrue(zero(DiagramParser.DataSet));
        assertTrue(evidence.getJSONArray("scenarioPairs").isEmpty());
        assertEquals(0,PaperMetrics.useCaseSimilarity(0,1));
    }
    @Test void entityMaskRemovesAttributesRelationsAndForcedGroups() {
        JSONObject evidence=InputLayerMask.apply("without-entities");
        assertTrue(DiagramParser.instancegetPostoEntity.values().stream().allMatch(n->n.startsWith("anonymous_entity_")));
        assertTrue(zero(DiagramParser.instancegetUCtoE));assertTrue(zero(DiagramParser.instancegetEtoE));
        assertTrue(DiagramParser.instancegetRelatedEntity.isEmpty());
        assertTrue(DiagramParser.instancegetOPstoEntity.values().stream().allMatch(Set::isEmpty));
        assertEquals(0,PaperMetrics.entitySimilarity(0,1));
        assertTrue(evidence.getJSONObject("entityAttributes").values().stream().allMatch(v->((JSONArray)v).isEmpty()));
    }
    @Test void operationMaskClearsIndirectAccessButRetainsActorSignals() {
        InputLayerMask.apply("without-operations");
        assertTrue(DiagramParser.instancegetOPstoEntity.isEmpty());assertTrue(zero(DiagramParser.instancegetUCtoE));
        assertTrue(DiagramParser.instancegetUCtoOp.values().stream().allMatch(Set::isEmpty));
        assertFalse(DiagramParser.instancegetActortoUC.isEmpty());
        for(int i=0;i<DiagramParser.numofUC;i++)for(int j=0;j<DiagramParser.numofUC;j++)
            assertTrue(PaperMetrics.useCaseSimilarity(i,j)<=.5+1e-12);
    }
    @Test void actorMaskPreservesOperationAndEntityInformation() {
        String ops=JSON.toJSONString(DiagramParser.instancegetUCtoOp),access=JSON.toJSONString(DiagramParser.instancegetUCtoE);
        InputLayerMask.apply("without-actors");assertTrue(DiagramParser.instancegetActortoUC.isEmpty());
        assertEquals(ops,JSON.toJSONString(DiagramParser.instancegetUCtoOp));assertEquals(access,JSON.toJSONString(DiagramParser.instancegetUCtoE));
    }
    @Test void fullMaskDoesNotChangeSeededSearch()throws Exception {
        RunConfig config=new RunConfig("fixture",20,3,.7,.5);config.populationSizing="legacy-fixed";
        RunResult direct=new SearchRunner().run(config);ModelLoader.load(Paths.get("cocome.remodel"));InputLayerMask.apply("full");
        RunResult wrapped=new SearchRunner().run(config);assertEquals(JSON.toJSONString(direct.population),JSON.toJSONString(wrapped.population));
    }
    @Test void restoringOriginalModelRestoresEvaluationInformation()throws Exception {
        double expected=PaperMetrics.entitySimilarity(0,1);
        InputLayerMask.apply("without-entities");assertEquals(0,PaperMetrics.entitySimilarity(0,1));
        ModelLoader.load(Paths.get("cocome.remodel"));assertEquals(expected,PaperMetrics.entitySimilarity(0,1));
        assertFalse(DiagramParser.instancegetPostoEntity.get(0).startsWith("anonymous_entity_"));
    }
}
