package merak.fsm.definition;

import java.util.HashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import merak.fsm.spi.ActionType;

/**
 * @author zshuo336@gmail.com
 *     <p>Action Definition - Defines an action to execute
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActionDefinition {

  /** Unique action ID */
  private String actionId;

  /** Action type (LLM, AGENT, FLOW, FIXED) */
  @Builder.Default private ActionType type = ActionType.FIXED;

  /**
   * Handler reference - LLM: prompt key (template reference) - AGENT: agent bean name (e.g.,
   * "exampleAgent") - FLOW: flow code (e.g., "example_pipeline") - FIXED: method reference (e.g.,
   * "recordStart")
   */
  private String handlerRef;

  /** Additional parameters for the action */
  @Builder.Default private Map<String, Object> params = new HashMap<>();

  /** Action description */
  private String description;

  /** Create a FIXED action */
  public static ActionDefinition fixed(String methodRef) {
    return ActionDefinition.builder()
        .actionId("fixed_" + java.util.UUID.randomUUID())
        .type(ActionType.FIXED)
        .handlerRef(methodRef)
        .build();
  }

  /** Create an LLM action */
  public static ActionDefinition llm(String themeCode) {
    return ActionDefinition.builder()
        .actionId("llm_" + java.util.UUID.randomUUID())
        .type(ActionType.LLM)
        .handlerRef(themeCode)
        .build();
  }

  /** Create an AGENT action */
  public static ActionDefinition agent(String agentBeanName) {
    return ActionDefinition.builder()
        .actionId("agent_" + java.util.UUID.randomUUID())
        .type(ActionType.AGENT)
        .handlerRef(agentBeanName)
        .build();
  }

  /** Create a FLOW action */
  public static ActionDefinition flow(String flowCode) {
    return ActionDefinition.builder()
        .actionId("flow_" + java.util.UUID.randomUUID())
        .type(ActionType.FLOW)
        .handlerRef(flowCode)
        .build();
  }
}
