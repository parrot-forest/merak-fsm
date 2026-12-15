package merak.fsm.core;

import java.time.*;
import java.util.*;
import java.util.function.Consumer;
import merak.fsm.action.*;
import merak.fsm.definition.*;
import merak.fsm.exception.FSMException;
import merak.fsm.router.*;
import merak.fsm.spi.*;

/**
 * Synchronous, instance-serialized execution with fail-stop actions and versioned snapshots.
 * External side effects are not transactional; providers coordinating processes must supply an
 * exclusive fenced operation protocol in addition to atomic snapshot writes.
 *
 * @author zshuo336@gmail.com
 */
public class StateMachineEngine<S, C> {
  private static final ThreadLocal<Set<String>> EXECUTING = ThreadLocal.withInitial(HashSet::new);
  private final StateMachineDefinition<S> definition;
  private final Map<S, StateDefinition<S>> states = new HashMap<>();
  private final String definitionVersion;
  private final TransitionRouter<S, C> router;
  private final ActionExecutor<C> actions;
  private final PersistenceProvider<S, C> persistence;
  private final ContextAdapter<C> adapter;
  private final Clock clock;
  private final ExecutionOptions options;
  private volatile Consumer<C> contextUpdateCallback;
  private volatile ExecutionListener<S> executionListener;

  public void setExecutionListener(ExecutionListener<S> listener) {
    this.executionListener = listener;
  }

  public StateMachineEngine(
      StateMachineDefinition<S> definition,
      TransitionRouter<S, C> router,
      ActionExecutor<C> actions,
      PersistenceProvider<S, C> persistence) {
    this(
        definition,
        router,
        actions,
        persistence,
        ContextValues.mapAdapter(),
        Clock.systemUTC(),
        ExecutionOptions.defaults());
  }

  public StateMachineEngine(
      StateMachineDefinition<S> definition,
      TransitionRouter<S, C> router,
      ActionExecutor<C> actions,
      PersistenceProvider<S, C> persistence,
      ContextAdapter<C> adapter,
      Clock clock,
      ExecutionOptions options) {
    DefinitionValidator.validate(definition);
    this.definition = DefinitionSnapshots.copy(definition);
    this.definitionVersion = DefinitionSnapshots.fingerprint(this.definition);
    this.router = Objects.requireNonNull(router);
    this.actions = Objects.requireNonNull(actions);
    this.persistence = Objects.requireNonNull(persistence);
    this.adapter = Objects.requireNonNull(adapter);
    this.clock = Objects.requireNonNull(clock);
    this.options = Objects.requireNonNull(options);
    if (!router.matchesDefinition(this.definition))
      throw new IllegalArgumentException("Router definition does not match engine definition");
    router.validateConditions(this.definition);
    for (var state : this.definition.getStates()) {
      states.put(state.getState(), state);
      actions.validateActions(state.getEntryActions());
      actions.validateActions(state.getExitActions());
      actions.validateActions(state.getDuringActions());
    }
    for (var transition : this.definition.getTransitions())
      actions.validateActions(transition.getActions());
    actions.freeze();
    router.freeze();
  }

  public StateMachineDefinition<S> getDefinition() {
    return DefinitionSnapshots.copy(definition);
  }

  public void setContextUpdateCallback(Consumer<C> callback) {
    this.contextUpdateCallback = callback;
  }

  public StateMachineInstance<S, C> create(String id, C context) {
    return createFrom(id, definition.getInitialState(), context);
  }

  public StateMachineInstance<S, C> createFrom(String id, S state, C context) {
    requireId(id);
    requireState(state);
    validateContext(context);
    return exclusive(
        id,
        () -> {
          if (persistence.exists(id)) throw new FSMException("Instance already exists: " + id);
          var instance =
              StateMachineInstance.<S, C>builder()
                  .instanceId(id)
                  .machineId(definition.getMachineId())
                  .definitionVersion(definitionVersion)
                  .currentState(state)
                  .context(adapter.copy(context))
                  .createdAt(clock.instant())
                  .build();
          if (!Objects.equals(state, definition.getInitialState()))
            instance.getSkippedStates().add(definition.getInitialState());
          var execution = new Execution(state);
          enter(instance);
          if (phase(instance, execution, states.get(state).getEntryActions(), "entry")) {
            completeIfFinal(instance);
            auto(instance, execution);
          }
          retain(instance, execution);
          if (!persistence.createIfAbsent(snapshot(instance)))
            throw new FSMException("Concurrent instance creation: " + id);
          return resultSnapshot(instance, execution);
        });
  }

  public StateMachineInstance<S, C> restore(String id) {
    requireId(id);
    return exclusive(
        id,
        () -> {
          var instance = load(id);
          if (instance == null) return null;
          if (instance.getStatus() == InstanceStatus.PAUSED) {
            long revision = instance.getVersion();
            Instant now = clock.instant();
            if (instance.getDeadline() != null && instance.getPausedAt() != null) {
              Duration pausedDuration = Duration.between(instance.getPausedAt(), now);
              if (!pausedDuration.isNegative()) {
                instance.setDeadline(instance.getDeadline().plus(pausedDuration));
              }
            }
            instance.setStatus(InstanceStatus.RUNNING);
            instance.setResumedAt(now);
            commit(instance, revision);
          }
          return snapshot(instance);
        });
  }

  /** Read-only committed snapshot, including while an action is running. */
  public StateMachineInstance<S, C> getInstance(String id) {
    if (id == null) return null;
    var instance = persistence.load(id);
    if (instance == null || !definition.getMachineId().equals(instance.getMachineId())) return null;
    return snapshot(instance);
  }

  public boolean hasRunningInstance(String id) {
    var instance = getInstance(id);
    return instance != null && instance.isRunning();
  }

  public TransitionResult<S> fire(String id, String event, Map<String, Object> input) {
    return fire(id, null, event, input);
  }

  /** eventId enables bounded, persisted deduplication; callers must reuse IDs on retries. */
  public TransitionResult<S> fire(
      String id, String eventId, String event, Map<String, Object> input) {
    if (event == null || event.isBlank()) throw new IllegalArgumentException("Event is required");
    return operate(id, eventId, input, false, event, false, null, null);
  }

  public TransitionResult<S> evaluate(String id, Map<String, Object> input) {
    return evaluate(id, null, input);
  }

  public TransitionResult<S> evaluate(String id, String eventId, Map<String, Object> input) {
    return operate(id, eventId, input, true, null, false, null, null);
  }

  public TransitionResult<S> handleTimeout(String id) {
    return handleTimeout(id, null, null);
  }

  /** Timers should pass their captured revision and state to reject stale delivery. */
  public TransitionResult<S> handleTimeout(String id, Long expectedVersion, S expectedState) {
    return operate(id, null, Map.of(), false, null, true, expectedVersion, expectedState);
  }

  private TransitionResult<S> operate(
      String id,
      String eventId,
      Map<String, Object> input,
      boolean evaluate,
      String event,
      boolean timeout,
      Long expectedVersion,
      S expectedState) {
    requireId(id);
    validatePayload(input);
    if (eventId != null && eventId.isBlank())
      throw new IllegalArgumentException("eventId cannot be blank");
    return exclusive(
        id,
        () -> {
          var instance = load(id);
          if (instance == null) return TransitionResult.error(null, "Instance not found: " + id);
          var execution = new Execution(instance.getCurrentState());
          if (eventId != null && instance.getProcessedEventIds().contains(eventId)) {
            execution.duplicate = true;
            return execution.result(instance);
          }
          if (!instance.isRunning())
            return TransitionResult.error(
                instance.getCurrentState(), "Instance is not running: " + instance.getStatus());
          if (timeout
              && (expectedVersion != null && instance.getVersion() != expectedVersion
                  || expectedState != null
                      && !Objects.equals(instance.getCurrentState(), expectedState)
                  || instance.getDeadline() == null
                  || clock.instant().isBefore(instance.getDeadline())))
            return execution.result(instance);
          long revision = instance.getVersion();
          try {
            if (input != null && !input.isEmpty()) {
              adapter.apply(instance.getContext(), input);
              changed(instance);
            }
            if (!timeout) instance.setLastInputAt(clock.instant());
            boolean proceed =
                !evaluate
                    || phase(
                        instance,
                        execution,
                        states.get(instance.getCurrentState()).getDuringActions(),
                        "during");
            if (proceed) {
              var route =
                  timeout
                      ? router.timeoutRoute(instance.getCurrentState())
                      : evaluate
                          ? router.autoRoute(instance.getCurrentState(), instance.getContext())
                          : router.route(instance.getCurrentState(), event, instance.getContext());
              if (route.isMatched()) {
                advance(instance, execution, route);
                auto(instance, execution);
              } else if (!evaluate && !timeout)
                phase(
                    instance,
                    execution,
                    states.get(instance.getCurrentState()).getDuringActions(),
                    "during");
            }
          } catch (RuntimeException ex) {
            fail(instance, execution, "routing", ex.getMessage(), ex);
          }
          if (eventId != null) {
            instance.getProcessedEventIds().add(eventId);
            trim(instance.getProcessedEventIds(), options.maxEventIds());
          }
          retain(instance, execution);
          commit(instance, revision);
          return execution.result(instance);
        });
  }

  /** Deletes an existing instance belonging to this state machine from persistence. */
  public boolean delete(String id) {
    requireId(id);
    return exclusive(
        id,
        () -> {
          var instance = load(id);
          if (instance == null) return false;
          persistence.delete(id);
          return true;
        });
  }

  public StateMachineInstance<S, C> jumpTo(String id, S target, String reason) {
    return jump(id, target, reason, false);
  }

  /**
   * Explicit audited reopening; callers must ensure previously executed side effects can be
   * repeated.
   */
  public StateMachineInstance<S, C> reopen(String id, S target, String reason) {
    return jump(id, target, reason, true);
  }

  private StateMachineInstance<S, C> jump(String id, S target, String reason, boolean reopen) {
    requireId(id);
    requireState(target);
    if (reason == null || reason.isBlank())
      throw new IllegalArgumentException("A jump/reopen reason is required");
    return exclusive(
        id,
        () -> {
          var instance = load(id);
          if (instance == null) throw new FSMException("Instance not found: " + id);
          if (instance.isTerminal() && !reopen)
            throw new FSMException("Terminal instance requires explicit reopen");
          if (instance.getStatus() == InstanceStatus.PAUSED && !reopen)
            throw new FSMException("Paused instance must be restored or reopened before jumpTo");
          long revision = instance.getVersion();
          if (reopen) {
            instance.setStatus(InstanceStatus.RUNNING);
            instance.setOutputAvailableAt(null);
            instance.setFailurePhase(null);
            instance.setFailureMessage(null);
          }
          var execution = new Execution(instance.getCurrentState());
          var route =
              RouteResult.matched(
                  TransitionDefinition.<S>builder()
                      .transitionId(reopen ? "REOPEN" : "MANUAL_JUMP")
                      .source(instance.getCurrentState())
                      .target(target)
                      .build(),
                  ConditionResult.satisfied());
          advance(instance, execution, route);
          if (!execution.steps.isEmpty()) execution.steps.get(0).setReason(reason);
          auto(instance, execution);
          retain(instance, execution);
          commit(instance, revision);
          return resultSnapshot(instance, execution);
        });
  }

  public void pause(String id) {
    status(id, true);
  }

  public void cancel(String id) {
    status(id, false);
  }

  private void status(String id, boolean pause) {
    requireId(id);
    exclusive(
        id,
        () -> {
          var instance = load(id);
          if (instance == null || instance.isTerminal() || pause && !instance.isRunning())
            return null;
          long revision = instance.getVersion();
          instance.setStatus(pause ? InstanceStatus.PAUSED : InstanceStatus.CANCELLED);
          if (pause) instance.setPausedAt(clock.instant());
          commit(instance, revision);
          return null;
        });
  }

  private void advance(
      StateMachineInstance<S, C> instance, Execution execution, RouteResult<S> route) {
    if (execution.failure != null) return;
    requireState(route.getTargetState());
    if (!Objects.equals(instance.getCurrentState(), route.getTransition().getSource()))
      throw new IllegalArgumentException("Route source does not match current state");
    var condition = route.getConditionResult();
    if (condition != null) {
      execution.conditions.add(condition);
      if (condition.getExtractedData() != null && !condition.getExtractedData().isEmpty()) {
        validatePayload(condition.getExtractedData());
        adapter.apply(instance.getContext(), condition.getExtractedData());
        execution.updates.putAll(condition.getExtractedData());
        changed(instance);
      }
    }
    if (!phase(
        instance, execution, states.get(instance.getCurrentState()).getExitActions(), "exit"))
      return;
    if (!phase(instance, execution, route.getTransition().getActions(), "transition")) return;
    S previous = instance.getCurrentState();
    instance.setPreviousState(previous);
    instance.setCurrentState(route.getTargetState());
    instance.setLastTransitionAt(clock.instant());
    enter(instance);
    var record =
        new StateMachineInstance.TransitionRecord<S>(
            previous,
            instance.getCurrentState(),
            route.getTransition().getTransitionId(),
            clock.instant(),
            null);
    instance.getTransitionHistory().add(record);
    execution.steps.add(record);
    if (phase(
        instance, execution, states.get(instance.getCurrentState()).getEntryActions(), "entry"))
      completeIfFinal(instance);
  }

  private void auto(StateMachineInstance<S, C> instance, Execution execution) {
    int steps = 0;
    while (instance.isRunning() && execution.failure == null) {
      try {
        var route = router.findAutoTransition(instance.getCurrentState());
        if (!route.isMatched()) break;
        if (++steps > options.maxAutoSteps()) {
          fail(instance, execution, "auto", "AUTO step budget exceeded", null);
          break;
        }
        advance(instance, execution, route);
      } catch (RuntimeException ex) {
        fail(instance, execution, "auto", ex.getMessage(), ex);
        break;
      }
    }
  }

  private boolean phase(
      StateMachineInstance<S, C> instance,
      Execution execution,
      List<ActionDefinition> definitions,
      String phase) {
    var result = actions.execute(definitions, instance.getContext());
    if (result.getOutputs() != null) execution.outputs.addAll(result.getOutputs());
    if (result.getContextUpdates() != null) execution.updates.putAll(result.getContextUpdates());
    if (result.getCompletedActionIds() != null)
      execution.completed.addAll(result.getCompletedActionIds());
    try {
      if (result.getContextUpdates() != null && !result.getContextUpdates().isEmpty())
        changed(instance);
    } catch (RuntimeException ex) {
      fail(instance, execution, "callback", ex.getMessage(), ex);
      return false;
    }
    if (!result.isSuccess()) {
      fail(instance, execution, phase, result.getErrorMessage(), result.getException());
      return false;
    }
    return true;
  }

  private void fail(
      StateMachineInstance<S, C> instance,
      Execution execution,
      String phase,
      String message,
      Exception cause) {
    execution.failure = message == null ? "Execution failed" : message;
    execution.phase = phase;
    execution.cause = cause;
    instance.setStatus(InstanceStatus.FAILED);
    instance.setFailurePhase(phase);
    instance.setFailureMessage(execution.failure);
  }

  private void enter(StateMachineInstance<S, C> instance) {
    requireState(instance.getCurrentState());
    instance.setEnteredAt(clock.instant());
    Duration timeout = states.get(instance.getCurrentState()).getTimeout();
    instance.setDeadline(timeout == null ? null : clock.instant().plus(timeout));
  }

  private void completeIfFinal(StateMachineInstance<S, C> instance) {
    if (states.get(instance.getCurrentState()).getType() == StateType.FINAL) {
      instance.setStatus(InstanceStatus.COMPLETED);
      instance.setDeadline(null);
      Duration delay = states.get(instance.getCurrentState()).getCompletionDelay();
      instance.setOutputAvailableAt(clock.instant().plus(delay == null ? Duration.ZERO : delay));
    }
  }

  private void changed(StateMachineInstance<S, C> instance) {
    instance.markContextDirty();
    var callback = contextUpdateCallback;
    if (callback != null) callback.accept(adapter.copy(instance.getContext()));
  }

  private void retain(StateMachineInstance<S, C> instance, Execution execution) {
    instance.getOutputHistory().addAll(execution.outputs);
    trim(instance.getOutputHistory(), options.maxOutputHistory());
    trim(instance.getTransitionHistory(), options.maxHistory());
  }

  private static void trim(List<?> values, int limit) {
    if (values.size() > limit) values.subList(0, values.size() - limit).clear();
  }

  private void commit(StateMachineInstance<S, C> instance, long expectedVersion) {
    instance.setVersion(expectedVersion + 1);
    if (!persistence.compareAndSet(snapshot(instance), expectedVersion))
      throw new FSMException("Snapshot conflict: " + instance.getInstanceId());
  }

  private StateMachineInstance<S, C> snapshot(StateMachineInstance<S, C> instance) {
    return InstanceSnapshots.copy(instance, adapter);
  }

  private StateMachineInstance<S, C> resultSnapshot(
      StateMachineInstance<S, C> instance, Execution execution) {
    execution.result(instance);
    var result = snapshot(instance);
    result.setOutputs(new ArrayList<>(execution.outputs));
    return result;
  }

  private StateMachineInstance<S, C> load(String id) {
    var stored = persistence.load(id);
    if (stored == null) return null;
    if (!definition.getMachineId().equals(stored.getMachineId()))
      throw new FSMException("Instance belongs to another machine: " + id);
    if (!definitionVersion.equals(stored.getDefinitionVersion()))
      throw new FSMException("Definition version mismatch: " + id);
    requireState(stored.getCurrentState());
    return snapshot(stored);
  }

  private <T> T exclusive(String id, java.util.function.Supplier<T> operation) {
    String scopeKey = System.identityHashCode(this) + ":" + id;
    Set<String> active = EXECUTING.get();
    if (active.contains(scopeKey))
      throw new FSMException(
          "Nested mutating engine calls on the same instance are not allowed; enqueue a follow-up event");
    return persistence.withInstanceLock(
        id,
        () -> {
          active.add(scopeKey);
          try {
            return operation.get();
          } finally {
            active.remove(scopeKey);
            if (active.isEmpty()) EXECUTING.remove();
          }
        });
  }

  private static void requireId(String id) {
    if (id == null || id.isBlank()) throw new IllegalArgumentException("instanceId is required");
  }

  private void requireState(S state) {
    if (!states.containsKey(state)) throw new IllegalArgumentException("Undefined state: " + state);
  }

  private void validateContext(C context) {
    Objects.requireNonNull(context, "context");
    adapter.copy(context);
    if (context instanceof Map<?, ?> map) validatePayload(map);
  }

  private static void validatePayload(Map<?, ?> input) {
    if (input != null && (input.containsKey("outputFrames") || input.containsKey("outputHistory")))
      throw new IllegalArgumentException(
          "Output metadata is reserved; use result.outputs and instance.outputHistory");
  }

  private final class Execution {
    final S origin;
    final String executionId = UUID.randomUUID().toString();
    final long startedNanos = System.nanoTime();
    boolean duplicate;
    final List<String> outputs = new ArrayList<>();
    final Map<String, Object> updates = new LinkedHashMap<>();
    final List<String> completed = new ArrayList<>();
    final List<StateMachineInstance.TransitionRecord<S>> steps = new ArrayList<>();
    final List<ConditionResult> conditions = new ArrayList<>();
    String failure;
    String phase;
    Exception cause;

    Execution(S origin) {
      this.origin = origin;
    }

    TransitionResult<S> result(StateMachineInstance<S, C> instance) {
      if (failure == null && instance.getStatus() == InstanceStatus.FAILED) {
        failure = instance.getFailureMessage();
        phase = instance.getFailurePhase();
      }
      var listener = executionListener;
      if (listener != null) {
        try {
          listener.onExecution(
              new ExecutionEvent<>(
                  executionId,
                  definition.getMachineId(),
                  instance.getInstanceId(),
                  origin,
                  instance.getCurrentState(),
                  instance.getStatus(),
                  phase,
                  duplicate,
                  steps.size(),
                  outputs.size(),
                  Math.max(0, System.nanoTime() - startedNanos),
                  clock.instant()));
        } catch (RuntimeException ex) {
          org.slf4j.LoggerFactory.getLogger(StateMachineEngine.class)
              .warn("Execution listener failed for {}", instance.getInstanceId(), ex);
        }
      }
      return TransitionResult.<S>builder()
          .executionId(executionId)
          .duplicate(duplicate)
          .fromState(origin)
          .toState(instance.getCurrentState())
          .transitioned(!steps.isEmpty())
          .transitionId(steps.isEmpty() ? null : steps.get(0).getTransitionId())
          .steps(new ArrayList<>(steps))
          .conditionResult(conditions.isEmpty() ? null : conditions.get(0))
          .conditionResults(new ArrayList<>(conditions))
          .completed(instance.getStatus() == InstanceStatus.COMPLETED)
          .outputAvailableAt(instance.getOutputAvailableAt())
          .outputs(new ArrayList<>(outputs))
          .actionResult(
              ActionResult.builder()
                  .success(failure == null)
                  .outputs(new ArrayList<>(outputs))
                  .contextUpdates(new LinkedHashMap<>(updates))
                  .completedActionIds(new ArrayList<>(completed))
                  .errorMessage(failure)
                  .exception(cause)
                  .build())
          .errorMessage(failure)
          .failedPhase(phase)
          .build();
    }
  }
}
