package merak.fsm.spring.config;

import java.util.Objects;
import merak.fsm.spi.ContextAdapter;

/**
 * Explicit per-machine POJO context type and copy/update adapter.
 *
 * @author zshuo336@gmail.com
 */
public record FSMContextBinding<C>(
    String machineId, Class<C> contextType, ContextAdapter<C> adapter) {
  public FSMContextBinding {
    if (machineId == null || machineId.isBlank())
      throw new IllegalArgumentException("machineId is required");
    Objects.requireNonNull(contextType);
    Objects.requireNonNull(adapter);
  }
}
