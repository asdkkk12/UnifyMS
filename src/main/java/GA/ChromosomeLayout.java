package GA;

import java.util.*;

/** Encoding view over the original model; never rewrites use cases or their relations. */
public final class ChromosomeLayout {
    public static final String VERSION="functional-class-layout-v1";
    public static final String PROJECTION="majority-operations-stable-operation-tie-v1";
    public static final String USECASE="usecase-class", OPERATION="operation-class";
    private static ChromosomeLayout active;
    private final Object source;
    private ArrayList<double[]> operationAccess;
    public final String mode;
    public final List<String> names=new ArrayList<>();
    public final List<String> operations=new ArrayList<>();
    public final Map<String,Integer> operationIndex=new TreeMap<>();
    private ChromosomeLayout(String mode) {
        validate(mode);this.mode=mode;source=DiagramParser.instancegetPostoUC;
        TreeSet<String> ops=new TreeSet<>();
        if(DiagramParser.instancegetOPstoEntity!=null)ops.addAll(DiagramParser.instancegetOPstoEntity.keySet());
        if(DiagramParser.instancegetUCtoOp!=null)for(Set<String> set:DiagramParser.instancegetUCtoOp.values())ops.addAll(set);
        operations.addAll(ops);for(int i=0;i<operations.size();i++)operationIndex.put(operations.get(i),i);
        if(operationMode()) {
            if(operations.isEmpty())throw new IllegalArgumentException("operation-class requires operations");
            List<String> missing=new ArrayList<>();
            for(int i=0;i<DiagramParser.numofUC;i++) {
                String uc=DiagramParser.instancegetPostoUC.get(i);
                if(DiagramParser.instancegetUCtoOp.getOrDefault(uc,new HashSet<>()).isEmpty())missing.add(uc);
            }
            if(!missing.isEmpty())throw new IllegalArgumentException("Cannot project use cases without operations: "+missing);
            names.addAll(operations);
        } else for(int i=0;i<DiagramParser.numofUC;i++)names.add(DiagramParser.instancegetPostoUC.get(i));
    }
    public static void validate(String mode){if(!USECASE.equals(mode)&&!OPERATION.equals(mode))throw new IllegalArgumentException("Unknown chromosomeMode: "+mode);}
    public static void configure(String mode){
        validate(mode);
        if(active==null||active.source!=DiagramParser.instancegetPostoUC||!active.mode.equals(mode))active=new ChromosomeLayout(mode);
    }
    public static ChromosomeLayout current(){
        if(active==null||active.source!=DiagramParser.instancegetPostoUC)active=new ChromosomeLayout(USECASE);
        return active;
    }
    public boolean operationMode(){return OPERATION.equals(mode);}
    public int count(){return names.size();}
    public int length(){return count()+DiagramParser.numofEntity;}
    public String mappingKey(){return operationMode()?"operations":"useCases";}
    public String stableId(int i){return (operationMode()?"operation:":"uc:")+i;}
    public Set<String> functionOperations(int i){return operationMode()?Collections.singleton(names.get(i)):DiagramParser.instancegetUCtoOp.getOrDefault(names.get(i),new HashSet<>());}
    public ArrayList<double[]> accessMatrix(){
        if(!operationMode())return DiagramParser.instancegetUCtoE;
        if(operationAccess!=null)return operationAccess;
        ArrayList<double[]> matrix=new ArrayList<>();
        for(String op:names){double[] row=new double[DiagramParser.numofEntity];Set<String> used=DiagramParser.instancegetOPstoEntity.getOrDefault(op,new HashSet<>());for(int e=0;e<row.length;e++)if(used.contains(DiagramParser.instancegetPostoEntity.get(e)))row[e]=1;matrix.add(row);}
        operationAccess=matrix;return matrix;
    }
    /** Original UC assignment; ties use the earliest operation belonging to a tied service. */
    public int[] projectUseCases(int[] assignment){
        int[] out=new int[DiagramParser.numofUC];
        for(int u=0;u<out.length;u++) {
            if(!operationMode()){out[u]=assignment[u];continue;}
            Set<String> ops=DiagramParser.instancegetUCtoOp.get(namesOfUseCase(u));
            Map<Integer,Integer> counts=new HashMap<>();
            for(String op:ops)counts.merge(assignment[operationIndex.get(op)],1,Integer::sum);
            int max=Collections.max(counts.values());
            for(String op:operations)if(ops.contains(op)&&counts.get(assignment[operationIndex.get(op)])==max){out[u]=assignment[operationIndex.get(op)];break;}
        }
        return out;
    }
    private String namesOfUseCase(int u){return DiagramParser.instancegetPostoUC.get(u);}
    public int caller(int[] genes,int uc,String operation){return genes[operationMode()?operationIndex.get(operation):uc];}
    public void requireCompatible(Map<String,?> binding){
        Object storedMode=binding.get("chromosomeMode");if(storedMode==null)storedMode=USECASE;
        if(!mode.equals(storedMode))throw new IllegalArgumentException("Chromosome mode mismatch; recalibrate for "+mode);
        if(operationMode())for(Map.Entry<String,Object> entry:metadata().entrySet())
            if(!Objects.equals(entry.getValue(),binding.get(entry.getKey())))throw new IllegalArgumentException("Encoding layout mismatch: "+entry.getKey());
    }
    /** Resolve overlapping forced groups without changing the legacy initializer path. */
    public void repairGroups(int[] genes){
        int n=DiagramParser.numofEntity;int[] parent=new int[n];for(int i=0;i<n;i++)parent[i]=i;
        if(DiagramParser.instancegetRelatedEntity!=null)for(List<Integer> group:DiagramParser.instancegetRelatedEntity) {
            for(int e:group)if(e<0||e>=n)throw new IllegalArgumentException("Invalid forced entity: "+e);
            for(int e:group){int a=e,b=group.get(0);while(parent[a]!=a)a=parent[a];while(parent[b]!=b)b=parent[b];parent[Math.max(a,b)]=Math.min(a,b);}
        }
        for(int e=0;e<n;e++){int a=e;while(parent[a]!=a)a=parent[a];genes[count()+e]=genes[count()+a];}
    }
    public Map<String,Object> metadata(){
        Map<String,Object> out=new LinkedHashMap<>();out.put("chromosomeMode",mode);out.put("layoutVersion",VERSION);out.put("useCaseProjection",PROJECTION);
        out.put("functionalNames",new ArrayList<>(names));List<String> ids=new ArrayList<>();for(int i=0;i<count();i++)ids.add(stableId(i));for(int e=0;e<DiagramParser.numofEntity;e++)ids.add("entity:"+e);
        out.put("geneOrder",ids);out.put("entityOffset",count());return out;
    }
}
