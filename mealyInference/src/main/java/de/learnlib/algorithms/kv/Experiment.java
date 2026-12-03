/* Copyright (C) 2013-2020 TU Dortmund
 * This file is part of LearnLib, http://www.learnlib.de/.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.learnlib.algorithms.kv;
import net.automatalib.graphs.concepts.GraphViewable;
import de.learnlib.algorithms.kv.StateInfo;

// import de.learnlib.ds.StateInfo;



import de.learnlib.api.algorithm.LearningAlgorithm;
import de.learnlib.api.logging.LearnLogger;
// import de.learnlib.ds.EquivalenceOracle;
import de.learnlib.api.oracle.EquivalenceOracle;



// import de.learnlib.api.oracle.EquivalenceOracle;
import de.learnlib.api.query.DefaultQuery;
// import de.learnlib.ds.MultiDTree;
import de.learnlib.datastructure.discriminationtree.MultiDTree;



import de.learnlib.filter.statistic.Counter;
import de.learnlib.util.statistics.SimpleProfiler;
import net.automatalib.automata.fsa.DFA;
import net.automatalib.automata.transducers.MealyMachine;
import net.automatalib.visualization.Visualization;
import net.automatalib.words.Alphabet;
import net.automatalib.words.Word;
import org.checkerframework.checker.nullness.qual.Nullable;
import de.learnlib.algorithms.kv.KearnsVaziraniMealy;
import de.learnlib.algorithms.kv.TreeCopyUtil;

/**
 * runs a learning experiment.
 *
 * @param <A> the automaton type
 *
 * @author falkhowar
 */
public class Experiment<A extends Object> {

    public static final String LEARNING_PROFILE_KEY = "Learning";
    public static final String COUNTEREXAMPLE_PROFILE_KEY = "Searching for counterexample";

    private static final LearnLogger LOGGER = LearnLogger.getLogger(Experiment.class);
    private final ExperimentImpl<?, ?> impl;
    private boolean logModels;
    private boolean profile;
    // Zero requests a converged seed; positive values stop before EQ in that round.
    private int seedRound = 7;
    private @Nullable String productName;
    private final Counter rounds = new Counter("learning rounds", "#");
    private @Nullable A finalHypothesis;
    // protected final Alphabet<I> imAlphabet;
    private MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> discrtree;

    public <I, D> Experiment(LearningAlgorithm<? extends A, I, D> learningAlgorithm,
                             EquivalenceOracle<? super A, I, D> equivalenceAlgorithm,
                             Alphabet<I> inputs) {
        this.impl = new ExperimentImpl<>(learningAlgorithm, equivalenceAlgorithm, inputs);
    }
    public MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> getDiscrtree() {
        return discrtree;
    }
    public void setDiscrtree(MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> discrtree) {
        this.discrtree = discrtree;
    }
    
    public A run(boolean first, @Nullable A hyp_Starter) {
        return run(first, hyp_Starter, null);
    }

    public A run(boolean first, @Nullable A hyp_Starter,
                 @Nullable MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> treeStarter) {
        if (this.finalHypothesis != null) {
            throw new IllegalStateException("Experiment has already been run");
        }

        if (treeStarter != null) {
            setDiscrtree(treeStarter);
        }

        finalHypothesis = impl.run(first, hyp_Starter, treeStarter);
        return finalHypothesis;
    }

    public A getFinalHypothesis() {
        if (finalHypothesis == null) {
            throw new IllegalStateException("Experiment has not yet been run");
        }

        return finalHypothesis;
    }

    private void profileStart(String taskname) {
        if (profile) {
            SimpleProfiler.start(taskname);
        }
    }

    private void profileStop(String taskname) {
        if (profile) {
            SimpleProfiler.stop(taskname);
        }
    }

    /**
     * @param logModels
     *         flag whether models should be logged
     */
    public void setLogModels(boolean logModels) {
        this.logModels = logModels;
    }

    /**
     * @param profile
     *         flag whether learning process should be profiled
     */
    public void setProfile(boolean profile) {
        this.profile = profile;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public void setSeedRound(int seedRound) {
        if (seedRound < 0) {
            throw new IllegalArgumentException("Seed round must be nonnegative (0 means convergence)");
        }
        this.seedRound = seedRound;
    }

    private void logStartingRound() {
        String message = "Starting round " + rounds.getCount();
        if (productName != null) {
            message += " for learning product " + productName;
        }
        LOGGER.logPhase(message);
        System.out.println(message);
    }

    /**
     * @return the rounds
     */
    public Counter getRounds() {
        return rounds;
    }

    private final class ExperimentImpl<I, D> {

        private final LearningAlgorithm<? extends A, I, D> learningAlgorithm;
        private final EquivalenceOracle<? super A, I, D> equivalenceAlgorithm;
        protected final Alphabet<I> inputs;
        private boolean initialVisualizationShown;
        private boolean finalVisualizationShown;

        ExperimentImpl(LearningAlgorithm<? extends A, I, D> learningAlgorithm,
                       EquivalenceOracle<? super A, I, D> equivalenceAlgorithm,
                       Alphabet<I> inputs) {
            this.learningAlgorithm = learningAlgorithm;
            this.equivalenceAlgorithm = equivalenceAlgorithm;
            this.inputs = inputs;
        }

        public A run(boolean first, @Nullable A hyp_starter,
                     @Nullable MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> treeStarter) {
            initialVisualizationShown = false;
            finalVisualizationShown = false;
            if (treeStarter != null) {
                setDiscrtree(treeStarter);
            }
            rounds.increment();
            logStartingRound();
            LOGGER.logPhase("Learning");
            System.out.println("Learning");

            profileStart(LEARNING_PROFILE_KEY);
            learningAlgorithm.startLearning();
            profileStop(LEARNING_PROFILE_KEY);

            A hyp = null;
            while (true) {
                
                
                if (rounds.getCount()==1 && hyp_starter != null){
                    hyp = hyp_starter;
                }
                else{
                hyp = learningAlgorithm.getHypothesisModel();
                // visualize FSM using its graph view, matching Visualization API
                // Visualization.visualize(((GraphViewable) hyp).graphView(), true);

            }
                //visualize fsm 
                // Visualization.visualize(((GraphViewable) hyp).graphView(), true);
                KearnsVaziraniMealy<String, Word<String>> kvLearner = (KearnsVaziraniMealy<String, Word<String>>) learningAlgorithm;
                //visualize discrimintation tree
                if(rounds.getCount()==3){
      
                }
                if(first && seedRound > 0 && rounds.getCount() == seedRound){
                    // Create a DEEP COPY of the tree at round 2
                    MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> tree_round2 = kvLearner.getDiscriminationTree();
                    setDiscrtree(tree_round2);
                    // showFinalVisualization(kvLearner, hyp);
                    return hyp;

                    // MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> tree_round2 = 
                    // TreeCopyUtil.deepCopyTree(kvLearner.getDiscriminationTree());
                
                    // setDiscrtree(tree_round2);
                    // System.out.println("========== DEEP COPY OF TREE SAVED AT ROUND 2 ==========");
                    // System.out.println("This snapshot will remain unchanged as learning continues");
                    // System.out.println("========================================================");
                }
                // MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> tree = kvLearner.getDiscriminationTree();
                // if (!initialVisualizationShown) {
                    // System.out.println("Visualizing first discrimination tree and hypothesis for this product.");
                    // Visualization.visualize(tree, true);
                    // Visualization.visualize(((GraphViewable) hyp).graphView(), true);
                    // initialVisualizationShown = true;
                // }
                if (logModels) {
                    LOGGER.logModel(hyp);
                }

                LOGGER.logPhase("Searching for counterexample");
                System.out.println("Searching for counterexample");
                profileStart(COUNTEREXAMPLE_PROFILE_KEY);
                DefaultQuery<I, D> ce = equivalenceAlgorithm.findCounterExample(hyp, inputs);
                profileStop(COUNTEREXAMPLE_PROFILE_KEY);
                if(getDiscrtree()!=null){
                }
                if (ce == null) {
                    // showFinalVisualization(kvLearner, hyp);
                    System.out.println("=============================Learned model is equivalent to the original model=========================");
                    
                    return hyp;
                }
                
                LOGGER.logCounterexample(ce.getInput().toString());

                // next round ...
                rounds.increment();
                logStartingRound();
                
                LOGGER.logPhase("Learning");

                profileStart(LEARNING_PROFILE_KEY);
                final boolean refined = learningAlgorithm.refineHypothesis(ce);
                profileStop(LEARNING_PROFILE_KEY);

                assert refined;
            }
        }
        private void showFinalVisualization(KearnsVaziraniMealy<String, Word<String>> kvLearner, A hyp) {
            if (finalVisualizationShown) {
                return;
            }
            System.out.println("Visualizing final discrimination tree and hypothesis for this product.");
            MultiDTree<String, Word<Word<String>>, StateInfo<String, Word<Word<String>>>> finalTree = kvLearner.getDiscriminationTree();
            Visualization.visualize(finalTree, true);
            Visualization.visualize(((GraphViewable) hyp).graphView(), true);
            finalVisualizationShown = true;
        }
    }

    public static class DFAExperiment<I> extends Experiment<DFA<?, I>> {
        public DFAExperiment(LearningAlgorithm<? extends DFA<?, I>, I, Boolean> learningAlgorithm,
                             EquivalenceOracle<? super DFA<?, I>, I, Boolean> equivalenceAlgorithm,
                             Alphabet<I> inputs) {
            super(learningAlgorithm, equivalenceAlgorithm, inputs);
        }

    }

    public static class MealyExperiment<I, O> extends Experiment<MealyMachine<?, I, ?, O>> {

        public MealyExperiment(LearningAlgorithm<? extends MealyMachine<?, I, ?, O>, I, Word<O>> learningAlgorithm,
                               EquivalenceOracle<? super MealyMachine<?, I, ?, O>, I, Word<O>> equivalenceAlgorithm,
                               Alphabet<I> inputs) {
            super(learningAlgorithm, equivalenceAlgorithm, inputs);
        }
        public MealyExperiment(
            EquivalenceOracle<? super MealyMachine<?, I, ?, O>, I, Word<O>> equivalenceAlgorithm
            ) {
            super(null, equivalenceAlgorithm, null);
        }

                


        // public MealyExperiment(
        //     LearningAlgorithm<? extends MealyMachine<?, I, ?, O>, I, Word<O>> learningAlgorithm
        //     ) {
        //     super(learningAlgorithm,null, null);
        // }
        public static void f() {
            EquivalenceOracle<MealyMachine<?, String, ?, Word<String>>, String, Word<Word<String>>> eqOracle = null;
		Experiment.MealyExperiment<String, Word<String>> experiment = 
		new Experiment.MealyExperiment<String, Word<String>>(eqOracle);
		
        }

    }   
    
}
