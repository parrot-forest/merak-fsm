package merak.fsm.persistence;

import merak.fsm.core.StateMachineInstance;
import merak.fsm.spi.InstanceStatus;
import merak.fsm.spi.PersistenceProvider;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * @author zshuo336@gmail.com
 *
 * In-Memory Persistence Provider - Default implementation for testing/development
 * NOT suitable for production use as data is lost on restart
 *
 * @param <S> State enum type
 * @param <C> Context type
 */
@Slf4j
public class InMemoryPersistence<S, C> implements PersistenceProvider<S, C> {

    private final Map<String, StateMachineInstance<S, C>> storage = new ConcurrentHashMap<>();

    @Override
    public void save(StateMachineInstance<S, C> instance) {
        if (instance == null || instance.getInstanceId() == null) {
            log.warn("Cannot save null instance or instance without ID");
            return;
        }
        storage.put(instance.getInstanceId(), instance);
        log.debug("Saved instance: instanceId={}, state={}", instance.getInstanceId(), instance.getCurrentState());
    }

    @Override
    public StateMachineInstance<S, C> load(String instanceId) {
        StateMachineInstance<S, C> instance = storage.get(instanceId);
        if (instance != null) {
            log.debug("Loaded instance: instanceId={}, state={}", instanceId, instance.getCurrentState());
        }
        return instance;
    }

    @Override
    public void delete(String instanceId) {
        storage.remove(instanceId);
        log.debug("Deleted instance: instanceId={}", instanceId);
    }

    @Override
    public boolean exists(String instanceId) {
        return storage.containsKey(instanceId);
    }

    @Override
    public List<StateMachineInstance<S, C>> findByMachineAndStatus(String machineId, InstanceStatus status) {
        return storage.values().stream()
                .filter(i -> i.getMachineId().equals(machineId))
                .filter(i -> status == null || i.getStatus() == status)
                .collect(Collectors.toList());
    }

    /**
     * Get all instances (for debugging)
     */
    public Map<String, StateMachineInstance<S, C>> getAll() {
        return new ConcurrentHashMap<>(storage);
    }

    /**
     * Get instance count
     */
    public int count() {
        return storage.size();
    }

    /**
     * Clear all instances
     */
    public void clear() {
        storage.clear();
        log.info("Cleared all in-memory instances");
    }
}
