package de.learnlib.algorithms.kv;

import java.util.Collection;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import de.learnlib.api.oracle.MembershipOracle;
import de.learnlib.api.query.Query;
import net.automatalib.commons.util.Pair;
import net.automatalib.words.Alphabet;
import net.automatalib.words.Word;

/**
 * Cached membership oracle that can be pruned after tree minimization so only queries tied to
 * surviving states/nodes remain (transition queries and discriminator queries).
 */
public class StructureAwareCachedMembershipOracle<I, O> implements StructurePruningMembershipOracle<I, O> {

    private MembershipOracle<I, O> delegate;
    private Map<Pair<Word<I>, Word<I>>, O> scopeCache;
    private final Map<Pair<Word<I>, Word<I>>, O> crossProductOmegaCache;
    private Alphabet<I> productAlphabet;
    private boolean allowCrossProductOmega;
    private final Map<Pair<Word<I>, Word<I>>, O> importedCandidates = new HashMap<>();

    private int cacheHits;
    private int cacheMisses;

    public StructureAwareCachedMembershipOracle(MembershipOracle<I, O> delegate) {
        this(delegate, new ConcurrentHashMap<>(), null, null, false);
    }

    public StructureAwareCachedMembershipOracle(MembershipOracle<I, O> delegate,
            Map<Pair<Word<I>, Word<I>>, O> scopeCache, Map<Pair<Word<I>, Word<I>>, O> crossProductOmegaCache,
            Alphabet<I> productAlphabet, boolean allowCrossProductOmega) {
        importedCandidates.clear();
        this.delegate = delegate;
        this.scopeCache = scopeCache;
        this.crossProductOmegaCache = crossProductOmegaCache;
        this.productAlphabet = productAlphabet;
        this.allowCrossProductOmega = allowCrossProductOmega;
    }

    public void reconfigure(MembershipOracle<I, O> delegate, Map<Pair<Word<I>, Word<I>>, O> scopeCache,
            Alphabet<I> productAlphabet, boolean allowCrossProductOmega) {
        importedCandidates.clear();
        this.delegate = delegate;
        this.scopeCache = scopeCache;
        this.productAlphabet = productAlphabet;
        this.allowCrossProductOmega = allowCrossProductOmega;
    }

    public void resetStatistics() {
        cacheHits = 0;
        cacheMisses = 0;
    }

    @Override
    public int pruneToStructure(Set<Pair<Word<I>, Word<I>>> survivingKeys) {
        importedCandidates.keySet().retainAll(survivingKeys);
        int removed = 0;
        removed += pruneMap(scopeCache, survivingKeys);
        if (allowCrossProductOmega && crossProductOmegaCache != null) {
            removed += pruneMap(crossProductOmegaCache, survivingKeys);
        }
        return removed;
    }

    private static <I, O> int pruneMap(Map<Pair<Word<I>, Word<I>>, O> cache,
            Set<Pair<Word<I>, Word<I>>> survivingKeys) {
        int before = cache.size();
        cache.keySet().retainAll(survivingKeys);
        return before - cache.size();
    }

    /**
     * Copies entries for {@code survivingKeys} from {@code sourceScopeCache} into this oracle's scope cache.
     */
    public void importSurvivingEntries(Map<Pair<Word<I>, Word<I>>, O> sourceScopeCache,
            Set<Pair<Word<I>, Word<I>>> survivingKeys) {
        for (Pair<Word<I>, Word<I>> key : survivingKeys) {
            O answer = sourceScopeCache.get(key);
            if (answer != null && !scopeCache.containsKey(key)) {
                importedCandidates.put(key, answer);
            }
        }

    }

    private static <I> boolean usesOnlySymbolsOutsideProduct(Word<I> prefix, Word<I> suffix,
            Alphabet<I> productAlphabet) {
        for (I symbol : prefix) {
            if (productAlphabet.containsSymbol(symbol)) {
                return false;
            }
        }
        for (I symbol : suffix) {
            if (productAlphabet.containsSymbol(symbol)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public O answerQuery(Word<I> prefix, Word<I> suffix) {
        Pair<Word<I>, Word<I>> cacheKey = Pair.of(prefix, suffix);

        O cached = scopeCache.get(cacheKey);
        if (cached != null) {
            cacheHits++;
            return cached;
        }

        if (allowCrossProductOmega && crossProductOmegaCache != null && productAlphabet != null
                && usesOnlySymbolsOutsideProduct(prefix, suffix, productAlphabet)) {
            O omegaAnswer = crossProductOmegaCache.get(cacheKey);
            if (omegaAnswer != null) {
                cacheHits++;
                scopeCache.put(cacheKey, omegaAnswer);
                return omegaAnswer;
            }
        }

        cacheMisses++;
        O result = delegate.answerQuery(prefix, suffix);
        scopeCache.put(cacheKey, result);
        // A Mealy suffix trace also witnesses all shorter continuations from this prefix.
        // Promote previous-product answers only when the current product confirms them.
        if (!importedCandidates.isEmpty() && result instanceof Word) {
            Word<?> outputs = (Word<?>) result;
            if (outputs.length() == suffix.length()) {
                for (int start = 0; start < suffix.length(); start++) {
                    Word<I> access = prefix.concat(suffix.prefix(start));
                    for (int end = start + 1; end <= suffix.length(); end++) {
                        Pair<Word<I>, Word<I>> key = Pair.of(access, suffix.subWord(start, end));
                        O candidate = importedCandidates.remove(key);
                        if (candidate != null && candidate.equals(outputs.subWord(start, end))) {
                            scopeCache.putIfAbsent(key, candidate);
                        }
                    }
                }
            }
        }
        if (allowCrossProductOmega && crossProductOmegaCache != null && productAlphabet != null
                && usesOnlySymbolsOutsideProduct(prefix, suffix, productAlphabet)) {
            crossProductOmegaCache.put(cacheKey, result);
        }
        return result;
    }

    @Override
    public O answerQuery(Word<I> query) {
        return answerQuery(Word.epsilon(), query);
    }

    @Override
    public void processQueries(Collection<? extends Query<I, O>> queries) {
        for (Query<I, O> query : queries) {
            O answer = answerQuery(query.getPrefix(), query.getSuffix());
            query.answer(answer);
        }
    }

    @Override
    public int getCacheSize() {
        return scopeCache.size();
    }

    public int getCacheHits() {
        return cacheHits;
    }

    public int getCacheMisses() {
        return cacheMisses;
    }

    public void printStatistics(String label) {
        int totalQueries = cacheHits + cacheMisses;
        System.out.println("\n╔════════════════════════════════════════════════════════╗");
        System.out.println("║              " + String.format("%-38s", label + " STATISTICS") + "║");
        System.out.println("╠════════════════════════════════════════════════════════╣");
        System.out.println("║  Total Queries:    " + String.format("%-30d", totalQueries) + "║");
        System.out.println("║  Cache Hits:       " + String.format("%-30d", cacheHits) + "║");
        System.out.println("║  Cache Misses:     " + String.format("%-30d", cacheMisses) + "║");
        System.out.println("║  Cache Size:       " + String.format("%-30d", scopeCache.size()) + "║");
        if (totalQueries > 0) {
            double hitRate = (cacheHits * 100.0) / totalQueries;
            System.out.println("║  Hit Rate:         " + String.format("%-29.2f%%", hitRate) + "║");
            System.out.println("║  Resets Saved:     " + String.format("%-30d", cacheHits) + "║");
        }
        System.out.println("╚════════════════════════════════════════════════════════╝\n");
    }
}
