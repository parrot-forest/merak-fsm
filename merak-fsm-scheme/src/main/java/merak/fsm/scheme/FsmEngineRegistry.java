package merak.fsm.scheme;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.core.StateMachineInstance;
import merak.fsm.core.TransitionResult;

/**
 * Per-JVM shared registry of {@link StateMachineEngine} instances.
 *
 * <p>Both Mode A ({@code merak-fsm-parrot} Parrot component) and Mode B ({@code (merak fsm)} Scheme
 * library) obtain engines from this registry so a given {@code machineId} always shares the exact
 * same {@link StateMachineEngine} and instance serialization locks.
 */
public final class FsmEngineRegistry {
  private static final FsmEngineRegistry SHARED = new FsmEngineRegistry();

  private final Map<String, ManagedMachine<?>> machines = new ConcurrentHashMap<>();

  public static FsmEngineRegistry shared() {
    return SHARED;
  }

  public ManagedMachine<String> registerStringMachine(
      String machineId, StateMachineEngine<String, Map<String, Object>> engine) {
    Map<String, String> byName = new LinkedHashMap<>();
    for (var s : engine.getDefinition().getStates()) {
      byName.put(s.getState(), s.getState());
    }
    return register(new ManagedMachine<>(machineId, engine, byName, byName));
  }

  public <S extends Enum<S>> ManagedMachine<S> registerEnumMachine(
      String machineId, Class<S> stateClass, StateMachineEngine<S, Map<String, Object>> engine) {
    Map<String, S> byName = new LinkedHashMap<>();
    Map<S, String> byEnum = new LinkedHashMap<>();
    for (S constant : stateClass.getEnumConstants()) {
      byName.put(constant.name(), constant);
      byEnum.put(constant, constant.name());
    }
    return register(new ManagedMachine<>(machineId, engine, byName, byEnum));
  }

  public <S> ManagedMachine<S> register(ManagedMachine<S> machine) {
    Objects.requireNonNull(machine, "machine");
    machines.put(machine.machineId(), machine);
    return machine;
  }

  public Optional<ManagedMachine<?>> find(String machineId) {
    return Optional.ofNullable(machines.get(machineId));
  }

  public void unregister(String machineId) {
    machines.remove(machineId);
  }

  public void clear() {
    machines.clear();
  }

  /** Type-safe wrapper pairing a {@link StateMachineEngine} with symbolic state-name mappings. */
  public static final class ManagedMachine<S> {
    private final String machineId;
    private final StateMachineEngine<S, Map<String, Object>> engine;
    private final Map<String, S> nameToState;
    private final Map<S, String> stateToName;

    public ManagedMachine(
        String machineId,
        StateMachineEngine<S, Map<String, Object>> engine,
        Map<String, S> nameToState,
        Map<S, String> stateToName) {
      this.machineId = Objects.requireNonNull(machineId, "machineId");
      this.engine = Objects.requireNonNull(engine, "engine");
      this.nameToState = Collections.unmodifiableMap(new LinkedHashMap<>(nameToState));
      this.stateToName = Collections.unmodifiableMap(new LinkedHashMap<>(stateToName));
    }

    public String machineId() {
      return machineId;
    }

    public StateMachineEngine<S, Map<String, Object>> engine() {
      return engine;
    }

    public S parseState(String name) {
      S state = nameToState.get(name);
      if (state == null) {
        throw new IllegalArgumentException("Unknown state '" + name + "' for machine " + machineId);
      }
      return state;
    }

    public String formatState(S state) {
      return state == null ? null : stateToName.getOrDefault(state, state.toString());
    }

    public StateMachineInstance<S, Map<String, Object>> create(
        String instanceId, Map<String, Object> context) {
      return engine.create(instanceId, context == null ? Map.of() : context);
    }

    public TransitionResult<S> fire(
        String instanceId, String eventId, String event, Map<String, Object> payload) {
      if (eventId != null && !eventId.isBlank()) {
        return engine.fire(instanceId, eventId, event, payload == null ? Map.of() : payload);
      }
      return engine.fire(instanceId, event, payload == null ? Map.of() : payload);
    }

    public StateMachineInstance<S, Map<String, Object>> getInstance(String instanceId) {
      return engine.getInstance(instanceId);
    }

    public TransitionResult<S> handleTimeout(
        String instanceId, Long expectedVersion, String expectedStateName) {
      if (expectedVersion == null && expectedStateName == null) {
        return engine.handleTimeout(instanceId);
      }
      S expectedState = expectedStateName == null ? null : parseState(expectedStateName);
      return engine.handleTimeout(instanceId, expectedVersion, expectedState);
    }

    public TransitionResult<S> evaluate(
        String instanceId, String eventId, Map<String, Object> payload) {
      if (eventId != null && !eventId.isBlank()) {
        return engine.evaluate(instanceId, eventId, payload == null ? Map.of() : payload);
      }
      return engine.evaluate(instanceId, payload == null ? Map.of() : payload);
    }

    public void pause(String instanceId) {
      engine.pause(instanceId);
    }

    public StateMachineInstance<S, Map<String, Object>> restore(String instanceId) {
      return engine.restore(instanceId);
    }

    public void cancel(String instanceId) {
      engine.cancel(instanceId);
    }

    public StateMachineInstance<S, Map<String, Object>> jumpTo(
        String instanceId, String targetStateName, String reason) {
      return engine.jumpTo(instanceId, parseState(targetStateName), reason);
    }

    public boolean delete(String instanceId) {
      return engine.delete(instanceId);
    }

    public StateMachineInstance<S, Map<String, Object>> reopen(
        String instanceId, String targetStateName, String reason) {
      return engine.reopen(instanceId, parseState(targetStateName), reason);
    }
  }
}
