package de.learnlib.algorithms.kv;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.learnlib.datastructure.discriminationtree.iterators.DiscriminationTreeIterators;
import de.learnlib.datastructure.discriminationtree.model.AbstractWordBasedDTNode;
import net.automatalib.commons.util.Pair;
import net.automatalib.words.Alphabet;
import net.automatalib.words.Word;

/**
 * Collects membership-query keys that are still meaningful after tree minimization:
 * surviving state access sequences, transition outputs, and discrimination-tree discriminators.
 */
public final class StructureQueryCollector {

    private StructureQueryCollector() {
    }

    /**
     * Builds the set of {@code (prefix, suffix)} pairs that the KV Mealy learner may query again
     * for the current discrimination tree and hypothesis.
     */
    public static <I, O> Set<Pair<Word<I>, Word<I>>> collectSurvivingQueryKeys(
            AbstractWordBasedDTNode<I, Word<O>, ?> root, Alphabet<I> alphabet) {

        Set<Pair<Word<I>, Word<I>>> keys = new HashSet<>();
        List<Word<I>> accessSequences = new ArrayList<>();
        List<Word<I>> discriminators = new ArrayList<>();

        DiscriminationTreeIterators.leafIterator(root).forEachRemaining(leaf -> {
            Object data = leaf.getData();
            if (data instanceof StateInfo) {
                @SuppressWarnings("unchecked")
                StateInfo<I, ?> stateInfo = (StateInfo<I, ?>) data;
                accessSequences.add(stateInfo.accessSequence);
            }
        });

        DiscriminationTreeIterators.nodeIterator(root).forEachRemaining(node -> {
            if (!node.isLeaf()) {
                Word<I> disc = node.getDiscriminator();
                if (disc != null && !disc.isEmpty()) {
                    discriminators.add(disc);
                }
            }
        });

        for (Word<I> accessSequence : accessSequences) {
            addTransitionQueries(keys, accessSequence, alphabet);
            addDiscriminatorQueries(keys, accessSequence, discriminators);
            addWordSplitQueries(keys, accessSequence);
            for (I sym : alphabet) {
                addDiscriminatorQueries(keys, accessSequence.append(sym), discriminators);
                addWordSplitQueries(keys, accessSequence.append(sym));
            }
        }

        return keys;
    }

    private static <I> void addTransitionQueries(Set<Pair<Word<I>, Word<I>>> keys, Word<I> accessSequence,
            Alphabet<I> alphabet) {
        for (I sym : alphabet) {
            keys.add(Pair.of(accessSequence, Word.fromLetter(sym)));
        }
    }

    private static <I> void addDiscriminatorQueries(Set<Pair<Word<I>, Word<I>>> keys, Word<I> prefix,
            List<Word<I>> discriminators) {
        for (int len = 0; len <= prefix.length(); len++) {
            Word<I> p = prefix.prefix(len);
            for (Word<I> disc : discriminators) {
                keys.add(Pair.of(p, disc));
            }
        }
    }

    /** Covers EQ and single-word membership queries that use a full input word split into prefix/suffix. */
    private static <I> void addWordSplitQueries(Set<Pair<Word<I>, Word<I>>> keys, Word<I> word) {
        for (int i = 0; i <= word.length(); i++) {
            for (int j = i + 1; j <= word.length(); j++) {
                keys.add(Pair.of(word.prefix(i), word.subWord(i, j)));
            }
        }
        keys.add(Pair.of(Word.epsilon(), word));
    }
}
