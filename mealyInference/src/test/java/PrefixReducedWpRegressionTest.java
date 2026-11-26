import de.learnlib.api.oracle.MembershipOracle;
import de.learnlib.api.query.DefaultQuery;
import de.learnlib.oracle.equivalence.WpMethodEQOracle;
import net.automatalib.automata.transducers.MealyMachine;
import net.automatalib.automata.transducers.impl.compact.CompactMealy;
import net.automatalib.words.Word;
import net.automatalib.words.Alphabet;
import net.automatalib.words.impl.Alphabets;
import net.automatalib.util.automata.conformance.WpMethodTestsIterator;
import java.util.*;
import java.util.stream.Collectors;

public final class PrefixReducedWpRegressionTest {
    static final Alphabet<Integer> INPUTS = Alphabets.fromArray(0,1);
    static CompactMealy<Integer,Integer> machine(int encoding) {
        CompactMealy<Integer,Integer> m = new CompactMealy<>(INPUTS);
        m.addInitialState(); m.addState();
        for(int state=0;state<2;state++) for(int input=0;input<2;input++) {
            int value=encoding & 3; encoding >>= 2;
            m.addTransition(state,input,value & 1,value >> 1);
        }
        return m;
    }
    static void require(boolean ok,String message) { if(!ok) throw new AssertionError(message); }
    public static void main(String[] args) {
        CompactMealy<Integer,Integer> hypothesis=machine(201);
        List<Word<Integer>> original=new ArrayList<>();
        new WpMethodTestsIterator<Integer>(hypothesis,INPUTS,2).forEachRemaining(original::add);
        for(int window:new int[]{1,3,8192,131072}) {
            MembershipOracle<Integer,Word<Integer>> identity=queries -> queries.forEach(q -> q.answer(hypothesis.computeOutput(q.getInput())));
            PrefixReducedWpMethodEQOracle<Integer,Integer> oracle=new PrefixReducedWpMethodEQOracle<>(identity,2,window);
            List<Word<Integer>> reduced=oracle.generateTestWords(hypothesis,INPUTS).collect(Collectors.toList());
            for(Word<Integer> word:original) require(reduced.stream().anyMatch(w -> w.length()>=word.length() && w.prefix(word.length()).equals(word)),"Lost original Wp test coverage");
            require(original.containsAll(reduced),"Introduced a test outside the original suite");
        }
        // Exhaustively compare detection on all 256 total binary-output two-state machines.
        for(int encoding=0;encoding<256;encoding++) {
            CompactMealy<Integer,Integer> target=machine(encoding);
            MembershipOracle<Integer,Word<Integer>> membership=queries -> queries.forEach(q -> q.answer(target.computeOutput(q.getInput())));
            DefaultQuery<Integer,Word<Integer>> before=new WpMethodEQOracle<MealyMachine<?,Integer,?,Integer>,Integer,Word<Integer>>(membership,2).findCounterExample(hypothesis,INPUTS);
            DefaultQuery<Integer,Word<Integer>> after=new PrefixReducedWpMethodEQOracle<>(membership,2).findCounterExample(hypothesis,INPUTS);
            require((before==null)==(after==null),"Changed detection for machine "+encoding);
            if(after!=null) require(after.getOutput().equals(target.computeOutput(after.getInput())) && !after.getOutput().equals(hypothesis.computeOutput(after.getInput())),"Invalid counterexample");
        }
        int[] counts={0};
        MembershipOracle<Integer,Word<Integer>> counted=queries -> queries.forEach(q -> {counts[0]++;q.answer(hypothesis.computeOutput(q.getInput()));});
        PrefixReducedWpMethodEQOracle<Integer,Integer> oracle=new PrefixReducedWpMethodEQOracle<>(counted,2);
        require(oracle.findCounterExample(hypothesis,INPUTS)==null,"False CE");
        int once=counts[0];
        oracle.findCounterExample(hypothesis,INPUTS);
        require(counts[0]==2*once,"Answers were reused across calls");
        require(once<original.size(),"No query reduction on the regression model");
        System.out.println("PASS: Wp prefix coverage, 256 target machines, real counterexamples, no answer reuse; tests "+original.size()+" -> "+once);
    }
}
