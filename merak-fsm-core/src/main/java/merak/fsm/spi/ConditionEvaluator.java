package merak.fsm.spi;

import merak.fsm.definition.ConditionDefinition;

/**
 * @author zshuo336@gmail.com
 *     <p>Condition Evaluator SPI - Interface for evaluating transition conditions Supports
 *     different condition types: RULE, LLM, COMPOSITE
 * @param <C> Context type
 */
public interface ConditionEvaluator<C> {

  /**
   * Evaluate condition
   *
   * @param condition condition definition
   * @param context current context
   * @return evaluation result with match info
   */
  ConditionResult evaluate(ConditionDefinition condition, C context);

  /**
   * Get supported condition type
   *
   * @return condition type this evaluator handles
   */
  ConditionType supportedType();

  /** Empty means all machines. Use explicit IDs for machine-specific implementations. */
  default java.util.Set<String> supportedMachineIds() {
    return java.util.Set.of();
  }
}
