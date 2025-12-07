package merak.fsm.spring.config;

import java.util.Objects;
import merak.fsm.spi.PersistenceProvider;

/**
 * Explicit per-machine storage and context compatibility boundary.
 *
 * @author zshuo336@gmail.com
 */
public record FSMPersistenceBinding<S, C>(
    String machineId, Class<?> contextType, PersistenceProvider<S, C> provider) {
  public FSMPersistenceBinding {
    if (machineId == null || machineId.isBlank()) {
      throw new IllegalArgumentException("machineId is required");
    }
    Objects.requireNonNull(contextType);
    Objects.requireNonNull(provider);
  }
}
