package merak.fsm.core;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import merak.fsm.action.ActionExecutor;
import merak.fsm.condition.AlwaysTrueEvaluator;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.definition.*;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.router.TransitionRouter;
import merak.fsm.spi.ActionHandler;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.ContextAdapter;
import merak.fsm.spi.PersistenceProvider;

/**
 * @author zshuo336@gmail.com
 *     <p>State Machine Builder - Fluent API for building state machine definitions and engines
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
  private ContextAdapter<C> contextAdapter = ContextValues.mapAdapter();
  private Clock clock = Clock.systemUTC();
  private merak.fsm.spi.ExecutionListener<S> executionListener;

  public StateMachineBuilder<S, C> executionListener(merak.fsm.spi.ExecutionListener<S> listener) {
    this.executionListener = listener;
    return this;
  }

  private ExecutionOptions executionOptions = ExecutionOptions.defaults();

  public StateMachineBuilder<S, C> contextAdapter(ContextAdapter<C> adapter) {
    this.contextAdapter = adapter;
    return this;
  }

  public StateMachineBuilder<S, C> clock(Clock clock) {
    this.clock = clock;
    return this;
  }

  public StateMachineBuilder<S, C> executionOptions(ExecutionOptions options) {
    this.executionOptions = options;
    return this;
  }

  private StateMachineBuilder(String machineId, Class<S> stateClass) {
    this.machineId = machineId;
    this.stateClass = stateClass;
  }

  /** Build an engine from a draft definition using the same assembly path as the fluent API. */
  public static <S, C> StateMachineBuilder<S, C> fromDefinition(
      StateMachineDefinition<S> definition) {
    DefinitionValidator.validate(definition);
    var snapshot = DefinitionSnapshots.copy(definition);
    var builder = new StateMachineBuilder<S, C>(snapshot.getMachineId(), snapshot.getStateClass());
    builder.name = snapshot.getName();
    builder.description = snapshot.getDescription();
    builder.initialState = snapshot.getInitialState();
    builder.states.addAll(snapshot.getStates());
    builder.transitions.addAll(snapshot.getTransitions());
    return builder;
  }

  /** Create a new builder */
  public static <S, C> StateMachineBuilder<S, C> create(String machineId, Class<S> stateClass) {
    return new StateMachineBuilder<>(machineId, stateClass);
  }

  /** Set machine name */
  public StateMachineBuilder<S, C> name(String name) {
    this.name = name;
    return this;
  }

  /** Set machine description */
  public StateMachineBuilder<S, C> description(String description) {
    this.description = description;
    return this;
  }

  /** Set initial state */
  public StateMachineBuilder<S, C> initialState(S state) {
    this.initialState = state;
    return this;
  }

  /** Define a state */
  public StateBuilder state(S state) {
    return new StateBuilder(state);
  }

  /** Define a transition */
  public TransitionBuilder transition(S from, S to) {
    return new TransitionBuilder(from, to);
  }

  /** Add a condition evaluator */
  public StateMachineBuilder<S, C> conditionEvaluator(ConditionEvaluator<C> evaluator) {
    this.conditionEvaluators.add(evaluator);
    return this;
  }

  /** Add an action handler */
  public StateMachineBuilder<S, C> actionHandler(ActionHandler<C> handler) {
    this.actionHandlers.add(handler);
    return this;
  }

  /** Set persistence provider */
  public StateMachineBuilder<S, C> persistence(PersistenceProvider<S, C> provider) {
    this.persistenceProvider = provider;
    return this;
  }

  /** Build the state machine definition */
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

  /** Build the complete state machine engine */
  public StateMachineEngine<S, C> build() {
    StateMachineDefinition<S> definition = buildDefinition();
    DefinitionValidator.validate(definition);

    // Create router
    TransitionRouter<S, C> router = new TransitionRouter<>(definition);

    // Register default evaluators
    if (conditionEvaluators.stream()
        .noneMatch(e -> e.supportedType() == merak.fsm.spi.ConditionType.ALWAYS))
      router.registerEvaluator(new AlwaysTrueEvaluator<>());
    if (conditionEvaluators.stream()
        .noneMatch(e -> e.supportedType() == merak.fsm.spi.ConditionType.RULE))
      router.registerEvaluator(new RuleConditionEvaluator<>());

    // Register custom evaluators
    for (ConditionEvaluator<C> evaluator : conditionEvaluators) {
      router.registerEvaluator(evaluator);
    }

    // Create action executor
    ActionExecutor<C> actionExecutor = new ActionExecutor<>(contextAdapter);

    // Register action handlers
    for (ActionHandler<C> handler : actionHandlers) {
      actionExecutor.registerHandler(handler);
    }

    // Create persistence
    PersistenceProvider<S, C> persistence = this.persistenceProvider;
    if (persistence == null) {
      persistence = new InMemoryPersistence<>(contextAdapter);
    }

    var engine =
        new StateMachineEngine<>(
            definition,
            router,
            actionExecutor,
            persistence,
            contextAdapter,
            clock,
            executionOptions);
    engine.setExecutionListener(executionListener);
    return engine;
  }

  /** State Builder - Fluent API for building state definitions */
  @Getter
  public class StateBuilder {
    private final S state;
    private StateType type = StateType.NORMAL;
    private final List<ActionDefinition> entryActions = new ArrayList<>();
    private final List<ActionDefinition> exitActions = new ArrayList<>();
    private final List<ActionDefinition> duringActions = new ArrayList<>();
    private Duration timeout;
    private S timeoutTarget;
    private Duration completionDelay;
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

    public StateBuilder completionDelay(Duration delay) {
      this.completionDelay = delay;
      return this;
    }

    public StateBuilder description(String description) {
      this.description = description;
      return this;
    }

    public StateMachineBuilder<S, C> end() {
      StateDefinition<S> def =
          StateDefinition.<S>builder()
              .state(state)
              .type(type)
              .entryActions(new ArrayList<>(entryActions))
              .exitActions(new ArrayList<>(exitActions))
              .duringActions(new ArrayList<>(duringActions))
              .timeout(timeout)
              .timeoutTarget(timeoutTarget)
              .completionDelay(completionDelay)
              .description(description)
              .build();
      StateMachineBuilder.this.states.add(def);
      return StateMachineBuilder.this;
    }
  }

  /** Transition Builder - Fluent API for building transition definitions */
  @Getter
  public class TransitionBuilder {
    private final S source;
    private final S target;
    private String transitionId;
    private boolean explicitId;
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
      this.explicitId = true;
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
      TransitionDefinition<S> def =
          TransitionDefinition.<S>builder()
              .transitionId(
                  explicitId
                      ? transitionId
                      : transitionId
                          + "_"
                          + DefinitionSnapshots.transitionIdentity(
                              event, condition, priority, actions))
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
