package merak.fsm.persistence;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import merak.fsm.core.ContextValues;
import merak.fsm.core.InstanceSnapshots;
import merak.fsm.core.StateMachineInstance;
import merak.fsm.spi.ContextAdapter;
import merak.fsm.spi.InstanceStatus;
import merak.fsm.spi.PersistenceProvider;

/**
 * Isolated in-memory snapshots with bounded striped instance locks. No restart durability.
 *
 * @author zshuo336@gmail.com
 */
public class InMemoryPersistence<S, C> implements PersistenceProvider<S, C> {
  private final Map<String, StateMachineInstance<S, C>> storage = new ConcurrentHashMap<>();
  private final ContextAdapter<C> adapter;
  private final java.util.concurrent.Semaphore slots;
  private final Object[] locks = new Object[128];

  public InMemoryPersistence() {
    this(ContextValues.mapAdapter());
  }

  public InMemoryPersistence(ContextAdapter<C> adapter) {
    this(adapter, 10000);
  }

  public InMemoryPersistence(ContextAdapter<C> adapter, int maxInstances) {
    if (maxInstances < 1) throw new IllegalArgumentException("maxInstances must be positive");
    this.slots = new java.util.concurrent.Semaphore(maxInstances);
    this.adapter = Objects.requireNonNull(adapter);
    Arrays.setAll(locks, i -> new Object());
  }

  public <T> T withInstanceLock(String id, Supplier<T> operation) {
    Objects.requireNonNull(id, "instanceId");
    synchronized (locks[(id.hashCode() & Integer.MAX_VALUE) % locks.length]) {
      return operation.get();
    }
  }

  public void save(StateMachineInstance<S, C> instance) {
    if (instance == null || instance.getInstanceId() == null) return;
    withInstanceLock(
        instance.getInstanceId(),
        () -> {
          var copy = InstanceSnapshots.copy(instance, adapter);
          if (!storage.containsKey(instance.getInstanceId()) && !slots.tryAcquire())
            throw new IllegalStateException(
                "In-memory instance capacity reached; delete retained terminal instances");
          storage.put(instance.getInstanceId(), copy);
          return null;
        });
  }

  public StateMachineInstance<S, C> load(String id) {
    return id == null ? null : InstanceSnapshots.copy(storage.get(id), adapter);
  }

  public void delete(String id) {
    if (id != null)
      withInstanceLock(
          id,
          () -> {
            if (storage.remove(id) != null) slots.release();
            return null;
          });
  }

  public boolean exists(String id) {
    return id != null && storage.containsKey(id);
  }

  public List<StateMachineInstance<S, C>> findByMachineAndStatus(String id, InstanceStatus status) {
    return storage.keySet().stream()
        .map(this::load)
        .filter(Objects::nonNull)
        .filter(
            s ->
                Objects.equals(s.getMachineId(), id) && (status == null || s.getStatus() == status))
        .toList();
  }

  public Map<String, StateMachineInstance<S, C>> getAll() {
    var result = new HashMap<String, StateMachineInstance<S, C>>();
    storage
        .keySet()
        .forEach(
            id -> {
              var value = load(id);
              if (value != null) result.put(id, value);
            });
    return Collections.unmodifiableMap(result);
  }

  public int count() {
    return storage.size();
  }

  public void clear() {
    new ArrayList<>(storage.keySet()).forEach(this::delete);
  }
}
