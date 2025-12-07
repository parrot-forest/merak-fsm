package merak.fsm.core;

import merak.fsm.definition.StateMachineDefinition;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author zshuo336@gmail.com
 *
 * State Machine Registry - Central registry for state machine definitions and engines
 */
@Slf4j
public class StateMachineRegistry {

    private final Map<String, StateMachineDefinition<?>> definitions = new ConcurrentHashMap<>();
    private final Map<String, StateMachineEngine<?, ?>> engines = new ConcurrentHashMap<>();

    /**
     * Register a state machine definition
     *
     * @param definition the definition to register
     */
    public void registerDefinition(StateMachineDefinition<?> definition) {
        String machineId = definition.getMachineId();
        if (definitions.containsKey(machineId)) {
            log.warn("Overwriting existing definition: machineId={}", machineId);
        }
        definitions.put(machineId, definition);
        log.info("Registered FSM definition: machineId={}", machineId);
    }

    /**
     * Register a state machine engine
     *
     * @param machineId unique machine ID
     * @param engine    the engine instance
     */
    public void registerEngine(String machineId, StateMachineEngine<?, ?> engine) {
        if (engines.containsKey(machineId)) {
            log.warn("Overwriting existing engine: machineId={}", machineId);
        }
        engines.put(machineId, engine);
        log.info("Registered FSM engine: machineId={}", machineId);
    }

    /**
     * Get a state machine definition
     *
     * @param machineId machine ID
     * @return definition or null
     */
    @SuppressWarnings("unchecked")
    public <S> StateMachineDefinition<S> getDefinition(String machineId) {
        return (StateMachineDefinition<S>) definitions.get(machineId);
    }

    /**
     * Get a state machine engine
     *
     * @param machineId machine ID
     * @return engine or null
     */
    @SuppressWarnings("unchecked")
    public <S, C> StateMachineEngine<S, C> getEngine(String machineId) {
        return (StateMachineEngine<S, C>) engines.get(machineId);
    }

    /**
     * Check if a definition exists
     *
     * @param machineId machine ID
     * @return true if exists
     */
    public boolean hasDefinition(String machineId) {
        return definitions.containsKey(machineId);
    }

    /**
     * Check if an engine exists
     *
     * @param machineId machine ID
     * @return true if exists
     */
    public boolean hasEngine(String machineId) {
        return engines.containsKey(machineId);
    }

    /**
     * Get all registered machine IDs
     *
     * @return set of machine IDs
     */
    public Set<String> getMachineIds() {
        return definitions.keySet();
    }

    /**
     * Check if a running instance exists for the given instance ID
     *
     * @param instanceId instance ID (must contain machine ID prefix)
     * @return true if running instance exists
     */
    public boolean hasRunningInstance(String instanceId) {
        // Extract machine ID from instance ID (e.g., "steps_123_1" -> look up in all engines)
        for (StateMachineEngine<?, ?> engine : engines.values()) {
            if (engine.hasRunningInstance(instanceId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Get engine by instance ID
     *
     * @param instanceId instance ID
     * @return engine or null
     */
    @SuppressWarnings("unchecked")
    public <S, C> StateMachineEngine<S, C> getEngineByInstanceId(String instanceId) {
        for (Map.Entry<String, StateMachineEngine<?, ?>> entry : engines.entrySet()) {
            if (instanceId.startsWith(entry.getKey())) {
                return (StateMachineEngine<S, C>) entry.getValue();
            }
        }
        return null;
    }

    /**
     * Unregister a definition
     *
     * @param machineId machine ID to remove
     */
    public void unregisterDefinition(String machineId) {
        definitions.remove(machineId);
        engines.remove(machineId);
        log.info("Unregistered FSM: machineId={}", machineId);
    }

    /**
     * Clear all registrations
     */
    public void clear() {
        definitions.clear();
        engines.clear();
        log.info("Cleared all FSM registrations");
    }
}
