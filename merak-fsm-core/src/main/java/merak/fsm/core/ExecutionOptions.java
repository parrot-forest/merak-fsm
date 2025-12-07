package merak.fsm.core;

/**
 * Finite budgets for a synchronous execution and retained instance metadata.
 *
 * @author zshuo336@gmail.com
 */
public record ExecutionOptions(
    int maxAutoSteps, int maxHistory, int maxOutputHistory, int maxEventIds) {
  public ExecutionOptions {
    if (maxAutoSteps < 1
        || maxAutoSteps > 10000
        || maxHistory < 1
        || maxOutputHistory < 1
        || maxEventIds < 1)
      throw new IllegalArgumentException(
          "Execution budgets must be positive; maxAutoSteps must be <= 10000");
  }

  public static ExecutionOptions defaults() {
    return new ExecutionOptions(128, 1000, 1000, 256);
  }
}
