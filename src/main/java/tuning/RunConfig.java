package tuning;

public class RunConfig {
    public String id;
    public String chromosomeMode=GA.ChromosomeLayout.USECASE;
    public int populationSize;
    public String populationSizing="input-aware";
    public GA.PopulationSizing.Result populationSizingEvidence;
    public int generations;
    public double crossoverProbability;
    public double crossP;
    public long seed = 11;
    /** Zero means run the nominal number of generations. */
    public long evaluationBudget;
    public RunConfig() {}
    public RunConfig(String id, int n, int g, double pc, double move) {
        this.id=id; populationSize=n; generations=g; crossoverProbability=pc; crossP=move;
    }
    public void validate() {
        GA.ChromosomeLayout.validate(chromosomeMode);
        if(!"input-aware".equals(populationSizing) && !"legacy-fixed".equals(populationSizing))
            throw new IllegalArgumentException("Unknown population sizing policy: "+populationSizing);
        boolean resolved="legacy-fixed".equals(populationSizing) || populationSizingEvidence!=null;
        if (id == null || !id.matches("[A-Za-z0-9_-]+") || (resolved && populationSize<2) || generations<1 ||
            !Double.isFinite(crossoverProbability) || crossoverProbability<0 || crossoverProbability>1 ||
            !Double.isFinite(crossP) || crossP<0 || crossP>1 || evaluationBudget<0)
            throw new IllegalArgumentException("Invalid run config: " + id);
        if (resolved && evaluationBudget>0 && evaluationBudget<4L*populationSize)
            throw new IllegalArgumentException("Budget must cover initial P, Q and final combined evaluation");
    }
    /** Call after model loading and before sessions capture the effective configuration. */
    public void resolvePopulationSize() {
        if("input-aware".equals(populationSizing)) {
            populationSizingEvidence=GA.PopulationSizing.calculate();populationSize=populationSizingEvidence.N;
        } else if("legacy-fixed".equals(populationSizing))populationSizingEvidence=null;
        else throw new IllegalArgumentException("Unknown population sizing policy: "+populationSizing);
        validate();
    }
}
