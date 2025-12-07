package merak.fsm.spi;

import merak.fsm.core.StateMachineInstance;

import java.util.List;

/**
 * @author zshuo336@gmail.com
 *
 * Persistence Provider SPI - Interface for state machine instance persistence
 * Applications can implement this to integrate with Redis/MySQL
 *
 * @param <S> State enum type
 * @param <C> Context type
 */
public interface PersistenceProvider<S, C> {

    /**
     * Save state machine instance
     *
     * @param instance instance to save
     */
    void save(StateMachineInstance<S, C> instance);

    /**
     * Load state machine instance by ID
     *
     * @param instanceId instance ID
     * @return loaded instance or null if not found
     */
    StateMachineInstance<S, C> load(String instanceId);

    /**
     * Delete state machine instance
     *
     * @param instanceId instance ID to delete
     */
    void delete(String instanceId);

    /**
     * Check if instance exists
     *
     * @param instanceId instance ID
     * @return true if exists
     */
    boolean exists(String instanceId);

    /**
     * Find instances by machine ID and status
     *
     * @param machineId machine definition ID
     * @param status    instance status
     * @return list of matching instances
     */
    List<StateMachineInstance<S, C>> findByMachineAndStatus(String machineId, InstanceStatus status);

}
