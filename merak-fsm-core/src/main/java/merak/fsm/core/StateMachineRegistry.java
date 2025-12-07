package merak.fsm.core;

import java.util.*;
import merak.fsm.definition.*;

/**
 * Synchronized registry with defensive definitions and exact instance ownership lookup.
 *
 * @author zshuo336@gmail.com
 */
public class StateMachineRegistry {
  private final Map<String, StateMachineDefinition<?>> definitions = new LinkedHashMap<>();
  private final Map<String, StateMachineEngine<?, ?>> engines = new LinkedHashMap<>();

  public synchronized void registerDefinition(StateMachineDefinition<?> definition) {
    Objects.requireNonNull(definition);
    if (definitions.containsKey(definition.getMachineId()))
      throw new IllegalArgumentException(
          "Duplicate machine definition: " + definition.getMachineId());
    definitions.put(definition.getMachineId(), DefinitionSnapshots.copy(definition));
  }

  public synchronized void registerEngine(String machineId, StateMachineEngine<?, ?> engine) {
    Objects.requireNonNull(machineId);
    Objects.requireNonNull(engine);
    if (engines.containsKey(machineId))
      throw new IllegalArgumentException("Duplicate machine engine: " + machineId);
    engines.put(machineId, engine);
  }

  public synchronized void register(StateMachineEngine<?, ?> engine) {
    var definition = engine.getDefinition();
    var id = definition.getMachineId();
    if (definitions.containsKey(id) || engines.containsKey(id))
      throw new IllegalArgumentException("Duplicate machine: " + id);
    definitions.put(id, definition);
    engines.put(id, engine);
  }

  @SuppressWarnings("unchecked")
  public synchronized <S> StateMachineDefinition<S> getDefinition(String id) {
    var definition = definitions.get(id);
    return definition == null
        ? null
        : (StateMachineDefinition<S>) DefinitionSnapshots.copy(definition);
  }

  @SuppressWarnings("unchecked")
  public synchronized <S, C> StateMachineEngine<S, C> getEngine(String id) {
    return (StateMachineEngine<S, C>) engines.get(id);
  }

  public synchronized boolean hasDefinition(String id) {
    return definitions.containsKey(id);
  }

  public synchronized boolean hasEngine(String id) {
    return engines.containsKey(id);
  }

  public synchronized Set<String> getMachineIds() {
    return Set.copyOf(definitions.keySet());
  }

  private synchronized List<StateMachineEngine<?, ?>> snapshot() {
    return List.copyOf(engines.values());
  }

  public boolean hasRunningInstance(String id) {
    return snapshot().stream().anyMatch(e -> e.hasRunningInstance(id));
  }

  @SuppressWarnings("unchecked")
  public <S, C> StateMachineEngine<S, C> getEngineByInstanceId(String id) {
    if (id == null) return null;
    StateMachineEngine<?, ?> result = null;
    for (var engine : snapshot())
      if (engine.getInstance(id) != null) {
        if (result != null)
          throw new IllegalStateException("Ambiguous instance ID; specify machineId: " + id);
        result = engine;
      }
    return (StateMachineEngine<S, C>) result;
  }

  public synchronized void unregisterDefinition(String id) {
    definitions.remove(id);
    engines.remove(id);
  }

  public synchronized void clear() {
    definitions.clear();
    engines.clear();
  }
}
