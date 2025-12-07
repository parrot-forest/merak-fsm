package merak.fsm.spring.config;

import lombok.Data;
import merak.fsm.core.ExecutionOptions;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Effective local execution settings. Unsupported storage/scheduler settings fail binding. External
 * storage and scheduling are explicit integrations, not configuration promises.
 *
 * @author zshuo336@gmail.com
 */
@Data
@ConfigurationProperties(prefix = "fsm", ignoreUnknownFields = false)
public class FSMProperties {
  private boolean enabled = true;
  private int maxAutoSteps = 128;
  private int maxHistory = 1000;
  private int maxOutputHistory = 1000;
  private int maxEventIds = 256;
  private int maxInstances = 10000;

  public ExecutionOptions executionOptions() {
    if (maxInstances < 1) throw new IllegalArgumentException("fsm.max-instances must be positive");
    return new ExecutionOptions(maxAutoSteps, maxHistory, maxOutputHistory, maxEventIds);
  }
}
