import de.learnlib.acex.analyzers.AcexAnalyzers;
import de.learnlib.algorithms.kv.IKearnsVaziraniMealy;
import de.learnlib.algorithms.kv.StateInfo;
import de.learnlib.api.oracle.MembershipOracle;
import de.learnlib.datastructure.discriminationtree.MultiDTree;
import de.learnlib.datastructure.discriminationtree.model.AbstractWordBasedDTNode;
import net.automatalib.automata.transducers.impl.compact.CompactMealy;
import net.automatalib.util.automata.Automata;
import net.automatalib.words.Alphabet;
import net.automatalib.words.Word;
import net.automatalib.words.impl.Alphabets;

/** Standalone regression for merging a misplaced initial leaf during product reuse. */
public class IncrementalMealyRelocationTest {
    private static final Alphabet<String> INPUTS = Alphabets.fromArray("step", "read");
    private static final Word<String> STEP = Word.fromLetter("step");
    private static final Word<String> READ = Word.fromLetter("read");

    public static void main(String[] args) {
        checkRelocation(1, false);
        checkRelocation(3, false);
        checkRelocation(3, true);
    }

    private static void checkRelocation(int size, boolean nested) {
        CompactMealy<String, Integer> target = new CompactMealy<>(INPUTS);
        for (int i = 0; i < size; i++) {
            target.addState();
        }
        target.setInitialState(0);
        for (int i = 0; i < size; i++) {
            target.addTransition(i, "step", (i + 1) % size, 0);
            target.addTransition(i, "read", i, i);
        }
        MembershipOracle<String, Word<Integer>> oracle = queries -> queries.forEach(q ->
                q.answer(target.computeSuffixOutput(q.getPrefix(), q.getSuffix())));
        MultiDTree<String, Word<Integer>, StateInfo<String, Word<Integer>>> tree = new MultiDTree<>(oracle);
        CompactMealy<String, Integer> seed = new CompactMealy<>(INPUTS);
        var root = tree.getRoot();
        var branches = root.split(nested ? STEP : READ, Word.fromLetter(-1), Word.fromLetter(0));
        putState(branches.nodeOld, seed.addIntInitialState(), Word.epsilon());
        var survivor = branches.nodeNew;
        if (nested) {
            survivor = survivor.split(READ, Word.fromLetter(0), Word.fromLetter(1)).nodeOld;
        }
        putState(survivor, seed.addIntState(), Word.fromSymbols("step", "step", "step"));
        if (size > 1) {
            putState(survivor.getParent().child(Word.fromLetter(1)), seed.addIntState(), STEP);
            // The missing read=2 branch will be discovered while rebuilding transitions.
        }

        var learner = new IKearnsVaziraniMealy<>(INPUTS, oracle, true, AcexAnalyzers.LINEAR_FWD, tree, seed);
        learner.startLearning();
        if (size == 1 ? !root.isLeaf() : !READ.equals(root.getDiscriminator())) {
            throw new AssertionError("Incorrect surviving discriminator");
        }
        if (Automata.findSeparatingWord(target, learner.getHypothesisModel(), INPUTS) != null) {
            throw new AssertionError("Rebuilt machine differs from the target");
        }
        if (!root.isLeaf()) {
            for (var leaf : root.getChildren()) {
                if (leaf.getParent() != root || leaf.getDepth() != 1 || leaf.getData().dtNode != leaf) {
                    throw new AssertionError("Broken promoted subtree");
                }
            }
        }
    }

    private static void putState(AbstractWordBasedDTNode<String, Word<Integer>, StateInfo<String, Word<Integer>>> leaf,
                                 int id, Word<String> access) {
        var state = new StateInfo<String, Word<Integer>>(id, access);
        leaf.setData(state);
        state.dtNode = leaf;
    }
}
