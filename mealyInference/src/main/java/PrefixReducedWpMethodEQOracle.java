import de.learnlib.api.oracle.MembershipOracle;
import de.learnlib.oracle.equivalence.WpMethodEQOracle;
import net.automatalib.automata.transducers.MealyMachine;
import net.automatalib.words.Word;

import java.util.*;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Removes redundant input tests within bounded windows of the original Wp suite.
 * For deterministic, resettable Mealy SULs, executing uv checks every output of u.
 * Every original test is therefore a prefix of a retained test. No SUL answers
 * are stored, and no information is shared between hypotheses or products.
 */
public final class PrefixReducedWpMethodEQOracle<I, O>
        extends WpMethodEQOracle<MealyMachine<?, I, ?, O>, I, Word<O>> {
    private final int windowSize;

    public PrefixReducedWpMethodEQOracle(MembershipOracle<I, Word<O>> oracle, int lookahead) {
        this(oracle, lookahead, 131072);
    }

    public PrefixReducedWpMethodEQOracle(MembershipOracle<I, Word<O>> oracle, int lookahead, int windowSize) {
        super(oracle, lookahead);
        if (windowSize < 1) throw new IllegalArgumentException("Window size must be positive");
        this.windowSize = windowSize;
    }

    @Override
    protected Stream<Word<I>> generateTestWords(MealyMachine<?, I, ?, O> hypothesis,
                                               Collection<? extends I> inputs) {
        Iterator<Word<I>> original = super.generateTestWords(hypothesis, inputs).iterator();
        Iterator<Word<I>> reduced = new Iterator<Word<I>>() {
            private Iterator<Word<I>> pending = Collections.emptyIterator();

            public boolean hasNext() {
                if (!pending.hasNext() && original.hasNext()) {
                    List<Word<I>> window = new ArrayList<>(windowSize);
                    while (window.size() < windowSize && original.hasNext()) window.add(original.next());
                    pending = maximalTests(window).iterator();
                }
                return pending.hasNext();
            }

            public Word<I> next() {
                if (!hasNext()) throw new NoSuchElementException();
                return pending.next();
            }
        };
        return StreamSupport.stream(Spliterators.spliteratorUnknownSize(reduced, Spliterator.ORDERED), false);
    }

    private static final class Node<I> {
        final Map<I, Node<I>> children = new HashMap<>();
        int firstIndex = -1;
    }

    static <I> List<Word<I>> maximalTests(List<Word<I>> tests) {
        Node<I> root = new Node<>();
        List<Node<I>> terminals = new ArrayList<>(tests.size());
        for (int i = 0; i < tests.size(); i++) {
            Node<I> node = root;
            for (I symbol : tests.get(i)) node = node.children.computeIfAbsent(symbol, k -> new Node<>());
            if (node.firstIndex < 0) node.firstIndex = i;
            terminals.add(node);
        }
        List<Word<I>> retained = new ArrayList<>();
        for (int i = 0; i < tests.size(); i++) {
            Node<I> node = terminals.get(i);
            if (node.firstIndex == i && node.children.isEmpty()) retained.add(tests.get(i));
        }
        return retained;
    }
}
