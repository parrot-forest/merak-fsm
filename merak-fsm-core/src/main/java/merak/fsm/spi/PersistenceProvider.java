package merak.fsm.spi;

import java.util.List;
import java.util.function.Supplier;
import merak.fsm.core.StateMachineInstance;

/**
 * @author zshuo336@gmail.com
 *     <p>Persistence Provider SPI - Interface for state machine instance persistence Applications
 *     can implement this to integrate with Redis/MySQL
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
   * @param status instance status
   * @return list of matching instances
   */
  List<StateMachineInstance<S, C>> findByMachineAndStatus(String machineId, InstanceStatus status);

  /**
   * Serializes an entire instance operation, including actions. The default protects only threads
   * sharing this provider object. Multi-process adapters MUST override with an exclusive
   * lease/fencing protocol; CAS alone cannot deduplicate external side effects.
   */
  default <T> T withInstanceLock(String instanceId, Supplier<T> operation) {
    synchronized (this) {
      return operation.get();
    }
  }

  /** Atomic only within this provider object by default. */
  default boolean createIfAbsent(StateMachineInstance<S, C> instance) {
    if (instance.getVersion() != 0)
      throw new IllegalArgumentException("New snapshots must start at version zero");
    return withInstanceLock(
        instance.getInstanceId(),
        () -> {
          if (exists(instance.getInstanceId())) return false;
          save(instance);
          return true;
        });
  }

  /** Durable adapters must implement backend-atomic revision comparison. */
  default boolean compareAndSet(StateMachineInstance<S, C> instance, long expectedVersion) {
    if (instance.getVersion() != expectedVersion + 1)
      throw new IllegalArgumentException("Snapshot revision must increase by one");
    return withInstanceLock(
        instance.getInstanceId(),
        () -> {
          var current = load(instance.getInstanceId());
          if (current == null || current.getVersion() != expectedVersion) return false;
          save(instance);
          return true;
        });
  }
}
