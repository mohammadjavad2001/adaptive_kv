package de.learnlib.algorithms.kv;

import java.util.Set;

import de.learnlib.api.oracle.MembershipOracle;
import net.automatalib.commons.util.Pair;
import net.automatalib.words.Word;

/**
 * Membership oracle whose cache can be pruned to queries related to surviving tree nodes/states.
 */
public interface StructurePruningMembershipOracle<I, O> extends MembershipOracle<I, O> {

    /**
     * Drops cached entries whose {@code (prefix, suffix)} is not in {@code survivingKeys}.
     *
     * @return number of entries removed
     */
    int pruneToStructure(Set<Pair<Word<I>, Word<I>>> survivingKeys);

    int getCacheSize();
}
