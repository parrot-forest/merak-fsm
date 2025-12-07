package merak.fsm.definition;

import java.util.HashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import merak.fsm.spi.ConditionType;

/**
 * @author zshuo336@gmail.com
 *     <p>Condition Definition - Defines a transition condition
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConditionDefinition {

  /** Unique condition ID */
  private String conditionId;

  /** Condition type (RULE, LLM, COMPOSITE) */
  @Builder.Default private ConditionType type = ConditionType.RULE;

  /**
   * Expression or template reference - For RULE: bounded comparison expression - For LLM: prompt
   * template reference (themeCode)
   */
  private String expression;

  /** Expected result expression for LLM conditions e.g., "matchedBranch != 'PAUSED'" */
  private String expectation;

  /** Additional parameters */
  @Builder.Default private Map<String, Object> params = new HashMap<>();

  /** Create an always-true condition */
  public static ConditionDefinition always() {
    return ConditionDefinition.builder().conditionId("always").type(ConditionType.ALWAYS).build();
  }

  /** Create a rule-based condition */
  public static ConditionDefinition rule(String expression) {
    return ConditionDefinition.builder()
        .conditionId("rule_" + java.util.UUID.randomUUID())
        .type(ConditionType.RULE)
        .expression(expression)
        .build();
  }

  /** Create an LLM-based condition */
  public static ConditionDefinition llm(String promptRef, String expectation) {
    return ConditionDefinition.builder()
        .conditionId("llm_" + java.util.UUID.randomUUID())
        .type(ConditionType.LLM)
        .expression(promptRef)
        .expectation(expectation)
        .build();
  }
}
