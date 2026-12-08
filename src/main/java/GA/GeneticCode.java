package GA;

import com.debacharya.nsgaii.datastructure.IntegerAllele;
import com.debacharya.nsgaii.plugin.GeneticCodeProducer;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class GeneticCode implements GeneticCodeProducer {
    @Override
    public List<IntegerAllele> produce(int length) {
        int up = length%1000;
        length = length/1000;
        List<IntegerAllele> geneticCode = new ArrayList();
        HashMap<Integer,String>  instancegetPostoUC = DiagramParser.instancegetPostoUC;
        int UCnum = ChromosomeLayout.current().count();
        ArrayList<Integer> sortedArray = new ArrayList<>();
        ArrayList<Integer> tempArray = new ArrayList<>();
        for (int i = 0; i < UCnum; ++i) {
            int value = SearchRandom.nextInt(up);
            tempArray.add(value);
            if (! sortedArray.contains(value))
            sortedArray.add(value);
        }
        Collections.sort(sortedArray);
        for (int i = 0; i < UCnum; i++) {
           // geneticCode.get(i).getGene() = sortedArray.indexOf(geneticCode.get(i).getGene());
            geneticCode.add(i, new IntegerAllele( sortedArray.indexOf(tempArray.get(i))));
        }

        for (int i = UCnum; i < length; i++) {
            int value = SearchRandom.nextInt(sortedArray.size());
            geneticCode.add(i, new IntegerAllele(value));
        }

        if(ChromosomeLayout.current().operationMode()) {
            int[] genes=new int[geneticCode.size()];for(int i=0;i<genes.length;i++)genes[i]=geneticCode.get(i).getGene();
            ChromosomeLayout.current().repairGroups(genes);for(int i=UCnum;i<genes.length;i++)geneticCode.set(i,new IntegerAllele(genes[i]));
        }
        return geneticCode;
    }
}