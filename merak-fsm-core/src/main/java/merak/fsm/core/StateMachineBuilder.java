package merak.fsm.core;

import merak.fsm.action.ActionExecutor;
import merak.fsm.condition.AlwaysTrueEvaluator;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.definition.*;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.router.TransitionRouter;
import merak.fsm.spi.ActionHandler;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.PersistenceProvider;
import lombok.Getter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * @author zshuo336@gmail.com
 *
 * State Machine Builder - Fluent API for building state machine definitions and engines
 *
 * @param <S> State enum type
 * @param <C> Context type
 */
public class StateMachineBuilder<S, C> {

    private final String machineId;
    private final Class<S> stateClass;

    private String name;
    private String description;
    private S initialState;

    private final List<StateDefinition<S>> states = new ArrayList<>();
    private final List<TransitionDefinition<S>> transitions = new ArrayList<>();
    private final List<ConditionEvaluator<C>> conditionEvaluators = new ArrayList<>();
    private final List<ActionHandler<C>> actionHandlers = new ArrayList<>();

    private PersistenceProvider<S, C> persistenceProvider;

    private StateMachineBuilder(String machineId, Class<S> stateClass) {
        this.machineId = machineId;
        this.stateClass = stateClass;
    }

    /**
     * Create a new builder
     */
    public static <S, C> StateMachineBuilder<S, C> create(String machineId, Class<S> stateClass) {
        return new StateMachineBuilder<>(machineId, stateClass);
    }

    /**
     * Set machine name
     */
    public StateMachineBuilder<S, C> name(String name) {
        this.name = name;
        return this;
    }

    /**
     * Set machine description
     */
    public StateMachineBuilder<S, C> description(String description) {
        this.description = description;
        return this;
    }

    /**
     * Set initial state
     */
    public StateMachineBuilder<S, C> initialState(S state) {
        this.initialState = state;
        return this;
    }

    /**
     * Define a state
     */
    public StateBuilder state(S state) {
        return new StateBuilder(state);
    }

    /**
     * Define a transition
     */
    public TransitionBuilder transition(S from, S to) {
        return new TransitionBuilder(from, to);
    }

    /**
     * Add a condition evaluator
     */
    public StateMachineBuilder<S, C> conditionEvaluator(ConditionEvaluator<C> evaluator) {
        this.conditionEvaluators.add(evaluator);
        return this;
    }

    /**
     * Add an action handler
     */
    public StateMachineBuilder<S, C> actionHandler(ActionHandler<C> handler) {
        this.actionHandlers.add(handler);
        return this;
    }

    /**
     * Set persistence provider
     */
    public StateMachineBuilder<S, C> persistence(PersistenceProvider<S, C> provider) {
        this.persistenceProvider = provider;
        return this;
    }

    /**
     * Build the state machine definition
     */
    public StateMachineDefinition<S> buildDefinition() {
        return StateMachineDefinition.<S>builder()
                .machineId(machineId)
                .name(name != null ? name : machineId)
                .description(description)
                .stateClass(stateClass)
                .initialState(initialState)
                .states(new ArrayList<>(states))
                .transitions(new ArrayList<>(transitions))
                .build();
    }

    /**
     * Build the complete state machine engine
     */
    public StateMachineEngine<S, C> build() {
        StateMachineDefinition<S> definition = buildDefinition();

        // Create router
        TransitionRouter<S, C> router = new TransitionRouter<>(definition);

        // Register default evaluators
        router.registerEvaluator(new AlwaysTrueEvaluator<>());
        router.registerEvaluator(new RuleConditionEvaluator<>());

        // Register custom evaluators
        for (ConditionEvaluator<C> evaluator : conditionEvaluators) {
            router.registerEvaluator(evaluator);
        }

        // Create action executor
        ActionExecutor<C> actionExecutor = new ActionExecutor<>();

        // Register action handlers
        for (ActionHandler<C> handler : actionHandlers) {
            actionExecutor.registerHandler(handler);
        }

        // Create persistence
        PersistenceProvider<S, C> persistence = this.persistenceProvider;
        if (persistence == null) {
            persistence = new InMemoryPersistence<>();
        }

        return new StateMachineEngine<>(definition, router, actionExecutor, persistence);
    }

    /**
     * State Builder - Fluent API for building state definitions
     */
    @Getter
    public class StateBuilder {
        private final S state;
        private StateType type = StateType.NORMAL;
        private final List<ActionDefinition> entryActions = new ArrayList<>();
        private final List<ActionDefinition> exitActions = new ArrayList<>();
        private final List<ActionDefinition> duringActions = new ArrayList<>();
        private Duration timeout;
        private S timeoutTarget;
        private String description;

        StateBuilder(S state) {
            this.state = state;
        }

        public StateBuilder type(StateType type) {
            this.type = type;
            return this;
        }

        public StateBuilder initial() {
            this.type = StateType.INITIAL;
            if (StateMachineBuilder.this.initialState == null) {
                StateMachineBuilder.this.initialState = this.state;
            }
            return this;
        }

        public StateBuilder finalState() {
            this.type = StateType.FINAL;
            return this;
        }

        public StateBuilder onEntry(ActionDefinition action) {
            this.entryActions.add(action);
            return this;
        }

        public StateBuilder onExit(ActionDefinition action) {
            this.exitActions.add(action);
            return this;
        }

        public StateBuilder during(ActionDefinition action) {
            this.duringActions.add(action);
            return this;
        }

        public StateBuilder timeout(Duration duration, S target) {
            this.timeout = duration;
            this.timeoutTarget = target;
            return this;
        }

        public StateBuilder description(String description) {
            this.description = description;
            return this;
        }

        public StateMachineBuilder<S, C> end() {
            StateDefinition<S> def = StateDefinition.<S>builder()
                    .state(state)
                    .type(type)
                    .entryActions(new ArrayList<>(entryActions))
                    .exitActions(new ArrayList<>(exitActions))
                    .duringActions(new ArrayList<>(duringActions))
                    .timeout(timeout)
                    .timeoutTarget(timeoutTarget)
                    .description(description)
                    .build();
            StateMachineBuilder.this.states.add(def);
            return StateMachineBuilder.this;
        }
    }

    /**
     * Transition Builder - Fluent API for building transition definitions
     */
    @Getter
    public class TransitionBuilder {
        private final S source;
        private final S target;
        private String transitionId;
        private String event;
        private ConditionDefinition condition;
        private final List<ActionDefinition> actions = new ArrayList<>();
        private int priority = 0;
        private String description;

        TransitionBuilder(S source, S target) {
            this.source = source;
            this.target = target;
            this.transitionId = source + "_to_" + target;
        }

        public TransitionBuilder id(String id) {
            this.transitionId = id;
            return this;
        }

        public TransitionBuilder event(String event) {
            this.event = event;
            return this;
        }

        public TransitionBuilder when(ConditionDefinition condition) {
            this.condition = condition;
            return this;
        }

        public TransitionBuilder when(String ruleExpression) {
            this.condition = ConditionDefinition.rule(ruleExpression);
            return this;
        }

        public TransitionBuilder always() {
            this.condition = ConditionDefinition.always();
            return this;
        }

        public TransitionBuilder action(ActionDefinition action) {
            this.actions.add(action);
            return this;
        }

        public TransitionBuilder priority(int priority) {
            this.priority = priority;
            return this;
        }

        public TransitionBuilder description(String description) {
            this.description = description;
            return this;
        }

        public StateMachineBuilder<S, C> end() {
            TransitionDefinition<S> def = TransitionDefinition.<S>builder()
                    .transitionId(transitionId)
                    .source(source)
                    .target(target)
                    .event(event)
                    .condition(condition)
                    .actions(new ArrayList<>(actions))
                    .priority(priority)
                    .description(description)
                    .build();
            StateMachineBuilder.this.transitions.add(def);
            return StateMachineBuilder.this;
        }
    }
}
