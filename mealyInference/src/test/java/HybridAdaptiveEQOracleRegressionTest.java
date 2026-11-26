import de.learnlib.api.oracle.MembershipOracle;
import de.learnlib.api.query.DefaultQuery;
import net.automatalib.automata.transducers.MealyMachine;
import net.automatalib.automata.transducers.impl.compact.CompactMealy;
import net.automatalib.words.Alphabet;
import net.automatalib.words.Word;
import net.automatalib.words.impl.Alphabets;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Standalone regression checks: run with java -ea HybridAdaptiveEQOracleRegressionTest. */
public final class HybridAdaptiveEQOracleRegressionTest {
    private static final Alphabet<String> INPUTS = Alphabets.fromArray("x", "a");

    private static final class CountingOracle implements MembershipOracle<String, Word<String>> {
        private final MealyMachine<?, String, ?, String> target;
        private final List<Word<String>> inputs = new ArrayList<>();

        CountingOracle(MealyMachine<?, String, ?, String> target) {
            this.target = target;
        }

        @Override
        public void processQueries(java.util.Collection<? extends de.learnlib.api.query.Query<String, Word<String>>> queries) {
            for (de.learnlib.api.query.Query<String, Word<String>> query : queries) {
                inputs.add(query.getInput());
                query.answer(target.computeOutput(query.getInput()).subWord(query.getPrefix().length()));
            }
        }
    }

    private static CompactMealy<String, String> loop(String aOutput) {
        CompactMealy<String, String> model = new CompactMealy<>(INPUTS);
        int state = model.addInitialState();
        model.addTransition(state, "x", state, "0");
        model.addTransition(state, "a", state, aOutput);
        return model;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        CompactMealy<String, String> target = loop("1");
        CompactMealy<String, String> wrong = loop("0");
        CountingOracle membership = new CountingOracle(target);
        HybridAdaptiveEQOracle<String, String> hybrid = new HybridAdaptiveEQOracle<>(
                membership, Collections.singletonList(target), INPUTS, Collections.emptySet(),
                100, 4, 4, 2, new Random(1));
        DefaultQuery<String, Word<String>> ce = hybrid.findCounterExample(wrong, INPUTS);
        require(ce != null, "Must find the output mismatch");
        require(ce.getOutput().equals(target.computeOutput(ce.getInput())), "CE must contain real target output");
        require(!ce.getOutput().equals(wrong.computeOutput(ce.getInput())), "CE must distinguish the current hypothesis");
        require(ce.getInput().equals(Word.fromSymbols("a")), "Irrelevant symbols should be removed from CE");
        int firstQueries = membership.inputs.size();
        hybrid.findCounterExample(wrong, INPUTS);
        require(membership.inputs.size() > firstQueries, "Repeated calls must query the SUL, without an answer cache");

        CountingOracle fallbackMembership = new CountingOracle(target);
        HybridAdaptiveEQOracle<String, String> fallback = new HybridAdaptiveEQOracle<>(
                fallbackMembership, Collections.emptyList(), INPUTS, Collections.emptySet(),
                0, 1, 4, 2, new Random(1));
        require(fallback.findCounterExample(wrong, INPUTS) != null, "Wp must run when Smart has no tests");
        require(fallback.findCounterExample(target, INPUTS) == null, "Equivalent model must not produce a false CE");

        CompactMealy<String, String> chain = new CompactMealy<>(INPUTS);
        int[] states = new int[7];
        states[0] = chain.addInitialState();
        for (int i = 1; i < states.length; i++) states[i] = chain.addState();
        for (int i = 0; i < states.length; i++) {
            chain.addTransition(states[i], "x", states[0], "0");
            chain.addTransition(states[i], "a", states[Math.min(i + 1, states.length - 1)], "0");
        }
        CountingOracle guidedMembership = new CountingOracle(chain);
        SmartAdaptiveEQOracle<String, String> smart = new SmartAdaptiveEQOracle<>(guidedMembership,
                Collections.singletonList(chain), INPUTS, Collections.emptySet(), 80, 1, 8, new Random(1));
        require(smart.findCounterExample(chain, INPUTS) == null, "Equal models must pass Smart");
        require(guidedMembership.inputs.size() == 80, "The total Smart budget must include all strategies");
        Word<String> deepAccess = Word.fromSymbols("a", "a", "a", "a", "a", "a");
        require(guidedMembership.inputs.subList(0, 40).stream().anyMatch(w ->
                w.length() > deepAccess.length() && w.prefix(deepAccess.length()).equals(deepAccess)),
                "State-extension phase must reach a deep state before probing it");
        require(guidedMembership.inputs.stream().allMatch(w -> w.length() >= 1 && w.length() <= 8),
                "State extensions must respect length limits");

        // Different previous models used to append entire prefixes repeatedly.
        CountingOracle differenceMembership = new CountingOracle(target);
        SmartAdaptiveEQOracle<String, String> differences = new SmartAdaptiveEQOracle<>(differenceMembership,
                java.util.Arrays.asList(target, wrong), INPUTS, Collections.emptySet(), 80, 4, 4, new Random(1));
        require(differences.findCounterExample(target, INPUTS) == null, "Guides must not override real SUL outputs");
        require(differenceMembership.inputs.stream().allMatch(w -> w.length() == 4),
                "Previous-product difference strategy must not duplicate input prefixes");
        System.out.println("PASS: real CE outputs, minimization, no answer cache, Wp fallback, state coverage, budgets and length limits");
    }
}
