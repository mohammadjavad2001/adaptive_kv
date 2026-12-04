package de.learnlib.algorithms.kv;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import de.learnlib.api.oracle.MembershipOracle;
import de.learnlib.datastructure.discriminationtree.MultiDTree;
import de.learnlib.datastructure.discriminationtree.model.AbstractWordBasedDTNode;
import net.automatalib.automata.transducers.impl.compact.CompactMealy;
import net.automatalib.words.Word;
import net.automatalib.words.impl.Alphabets;

/** Standalone regressions; run with java -ea (no test framework dependency). */
public final class AdaptiveRebuildRegression {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void remove(IKearnsVaziraniMealy<String, String> learner,
                               AbstractWordBasedDTNode<String, Word<String>, StateInfo<String, Word<String>>> leaf)
            throws Exception {
        Method method = IKearnsVaziraniMealy.class.getDeclaredMethod("removeLeaf", AbstractWordBasedDTNode.class);
        method.setAccessible(true);
        method.invoke(learner, leaf);
    }

    private static void multiwayRemovalPreservesOtherBranches() throws Exception {
        MembershipOracle<String, Word<String>> oracle = queries -> {
            throw new AssertionError("Deleting an edge must not query the target");
        };
        var removed = new StateInfo<String, Word<String>>(0, Word.fromLetter("a"));
        var initial = new StateInfo<String, Word<String>>(1, Word.epsilon());
        var third = new StateInfo<String, Word<String>>(2, Word.fromSymbols("a", "a"));
        var tree = new MultiDTree<String, Word<String>, StateInfo<String, Word<String>>>(removed, oracle);
        var root = tree.getRoot();
        var split = root.split(Word.fromLetter("a"), Word.fromLetter("removed"), Word.fromLetter("initial"), initial);
        removed.dtNode = split.nodeOld;
        initial.dtNode = split.nodeNew;
        third.dtNode = root.child(Word.fromLetter("third"), third);
        var oldHypothesis = new CompactMealy<String, String>(Alphabets.fromArray("a"));
        for (int i = 0; i < 3; i++) oldHypothesis.addIntState();
        oldHypothesis.setInitialState(1);
        var learner = new IKearnsVaziraniMealy<String, String>(Alphabets.fromArray("a"), oracle, true, null, tree, oldHypothesis);
        remove(learner, split.nodeOld);
        require(!root.isLeaf() && root.getChildren().size() == 2, "Deletion discarded another Mealy output branch");
        require(root.getChild(Word.fromLetter("initial")).getData() == initial, "Initial access sequence was lost");
        require(root.getChild(Word.fromLetter("third")).getData() == third, "Unrelated branch was lost");
        remove(learner, third.dtNode);
        require(root.isLeaf() && root.getData() == initial && initial.dtNode == root,
                "Single remaining branch was not promoted consistently");
    }

    private static void discoveredStatesBelongToRebuiltModel() throws Exception {
        MembershipOracle<String, Word<String>> oracle = queries -> {
            for (var query : queries) {
                int parity = query.getPrefix().length() % 2;
                java.util.List<String> output = new java.util.ArrayList<>();
                for (String ignored : query.getSuffix()) {
                    output.add(Integer.toString(parity));
                    parity = 1 - parity;
                }
                query.answer(Word.fromList(output));
            }
        };
        var initial = new StateInfo<String, Word<String>>(0, Word.epsilon());
        var tree = new MultiDTree<String, Word<String>, StateInfo<String, Word<String>>>(initial, oracle);
        var split = tree.getRoot().split(Word.fromLetter("a"), Word.fromLetter("0"), Word.fromLetter("1"), null);
        initial.dtNode = split.nodeOld;
        // The inherited model is larger than the surviving tree. Closure must
        // discover the missing second state with new ID 1, not inherited ID 16.
        var inherited = new CompactMealy<String, String>(Alphabets.fromArray("a"));
        for (int i = 0; i < 16; i++) inherited.addIntState();
        inherited.setInitialState(0);
        var learner = new IKearnsVaziraniMealy<String, String>(Alphabets.fromArray("a"), oracle, true, null, tree, inherited);
        Method rebuild = IKearnsVaziraniMealy.class.getDeclaredMethod("rebuildHypothesis", Set.class);
        rebuild.setAccessible(true);
        rebuild.invoke(learner, Collections.emptySet());
        require(inherited.size() == 16, "Closure mutated the inherited hypothesis");
        require(learner.hypothesis.size() == 2, "Closure did not discover the reachable second state");
        for (int length = 0; length <= 20; length++) {
            Word<String> input = Word.fromList(Collections.nCopies(length, "a"));
            require(learner.hypothesis.computeOutput(input).equals(oracle.answerQuery(input)), "Rebuilt behavior differs at length " + length);
        }
        for (int state : learner.hypothesis.getStates()) {
            int target = learner.hypothesis.getSuccessor(state, "a");
            require(target >= 0 && target < 2, "Transition points outside the rebuilt state set");
        }
    }

    public static void main(String[] args) throws Exception {
        multiwayRemovalPreservesOtherBranches();
        discoveredStatesBelongToRebuiltModel();
        System.out.println("PASS: multiway branch preservation and reachable-state closure");
    }
}
