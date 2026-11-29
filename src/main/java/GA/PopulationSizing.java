package GA;

import java.util.*;

/** Input-only population sizing, following the group-report PDF (pages 1–2). */
public final class PopulationSizing {
    public static final String VERSION="input-aware-population-v1";
    private PopulationSizing() {}

    /** Stable, serializable evidence; D is effective size, not physical chromosome length. */
    public static final class Result {
        public String version=VERSION;
        public String source="组会报告 (3).pdf, pages 1–2";
        public int U,E,E_eff,O,D,N;
        public double S_E,S_O,N_raw;
        public List<List<Integer>> entityGroups=new ArrayList<>();
        public List<Integer> d_g=new ArrayList<>();
        public Map<String,Integer> c_o=new TreeMap<>();
    }

    public static int target(double raw) {
        if(!Double.isFinite(raw))throw new IllegalArgumentException("Non-finite population size");
        return 20*(int)Math.ceil(Math.min(400,Math.max(80,raw))/20);
    }

    public static Result calculate() {
        Result r=new Result();r.U=DiagramParser.numofUC;r.E=DiagramParser.numofEntity;
        if(r.U<1 || r.E<0)throw new IllegalArgumentException("Population sizing requires U >= 1 and E >= 0");
        Set<String> useCases=names(DiagramParser.instancegetPostoUC,r.U,"use case");
        Set<String> entities=names(DiagramParser.instancegetPostoEntity,r.E,"entity");
        require(DiagramParser.instancegetUCtoEntity!=null && DiagramParser.instancegetUCtoOp!=null &&
                DiagramParser.instancegetOPstoEntity!=null,"Missing population sizing dependency maps");
        validateMapping(DiagramParser.instancegetUCtoEntity,useCases,entities,"use case/entity");
        validateMapping(DiagramParser.instancegetUCtoOp,useCases,null,"use case/operation");
        validateMapping(DiagramParser.instancegetOPstoEntity,null,entities,"operation/entity");
        int[] parent=new int[r.E];for(int e=0;e<r.E;e++)parent[e]=e;
        if(DiagramParser.instancegetRelatedEntity!=null)for(List<Integer> group:DiagramParser.instancegetRelatedEntity) {
            require(group!=null,"Null forced entity group");
            for(Integer e:group)require(e!=null && e>=0 && e<r.E,"Invalid forced entity index: "+e);
            for(int i=1;i<group.size();i++) {
                int a=root(parent,group.get(0)),b=root(parent,group.get(i));parent[Math.max(a,b)]=Math.min(a,b);
            }
        }
        // Repeated zero placeholders in the Java parser contain no distinct entity pair.
        Map<Integer,List<Integer>> groups=new TreeMap<>();
        for(int e=0;e<r.E;e++)groups.computeIfAbsent(root(parent,e),k->new ArrayList<>()).add(e);
        r.entityGroups.addAll(groups.values());r.E_eff=groups.size();r.D=r.U+r.E_eff;
        for(List<Integer> group:r.entityGroups) {
            int callers=0;
            for(int u=0;u<r.U;u++) {
                String name=DiagramParser.instancegetPostoUC.get(u);
                require(DiagramParser.instancegetUCtoEntity.containsKey(name),"Missing entity mapping for use case: "+name);
                Set<String> accessed=DiagramParser.instancegetUCtoEntity.get(name);
                for(int e:group)if(accessed.contains(DiagramParser.instancegetPostoEntity.get(e))){callers++;break;}
            }
            r.d_g.add(callers);r.S_E+=sharing(callers);
        }
        if(r.E_eff>0)r.S_E/=r.E_eff;
        for(String op:DiagramParser.instancegetOPstoEntity.keySet())r.c_o.put(op,0);
        for(String name:useCases) {
            require(DiagramParser.instancegetUCtoOp.containsKey(name),"Missing operation mapping for use case: "+name);
            for(String op:DiagramParser.instancegetUCtoOp.get(name))r.c_o.merge(op,1,Integer::sum);
        }
        r.O=r.c_o.size();for(int callers:r.c_o.values())r.S_O+=sharing(callers);
        if(r.O>0)r.S_O/=r.O;
        r.N_raw=(40+4.0*r.D)*(1+0.5*r.S_E+0.25*r.S_O);r.N=target(r.N_raw);
        return r;
    }
    private static double sharing(int callers){return (double)Math.max(callers-1,0)/Math.max(callers,1);}
    private static int root(int[] parents,int e){while(parents[e]!=e){parents[e]=parents[parents[e]];e=parents[e];}return e;}
    private static Set<String> names(Map<Integer,String> map,int size,String kind) {
        require(map!=null && map.size()==size,"Invalid "+kind+" index map");Set<String> names=new HashSet<>();
        for(int i=0;i<size;i++)require(map.get(i)!=null && names.add(map.get(i)),"Invalid/duplicate "+kind+" at index "+i);
        return names;
    }
    private static void validateMapping(Map<String,? extends Set<String>> map,Set<String> sources,Set<String> targets,String kind) {
        for(Map.Entry<String,? extends Set<String>> entry:map.entrySet()) {
            require(entry.getKey()!=null && (sources==null || sources.contains(entry.getKey())),"Unknown "+kind+" source: "+entry.getKey());
            require(entry.getValue()!=null,"Null "+kind+" targets");
            for(String target:entry.getValue())require(target!=null && (targets==null || targets.contains(target)),"Unknown "+kind+" target: "+target);
        }
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalArgumentException(message);}
}
