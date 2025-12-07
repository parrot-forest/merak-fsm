package merak.fsm.spi;

import merak.fsm.action.ActionResult;
import merak.fsm.definition.ActionDefinition;

/**
 * @author zshuo336@gmail.com
 *     <p>Action Handler SPI - Interface for executing actions Applications can implement this to
 *     define custom action handlers
 * @param <C> Context type
 */
public interface ActionHandler<C> {

  /**
   * Execute the action
   *
   * @param action action definition
   * @param context current context
   * @return action execution result
   */
  ActionResult execute(ActionDefinition action, C context);

  /**
   * Get supported action type
   *
   * @return action type this handler handles
   */
  ActionType supportedType();

  /**
   * Get handler ID (for matching with actionRef)
   *
   * @return handler identifier
   */
  default String getHandlerId() {
    return this.getClass().getSimpleName();
  }

  /** Empty means all machines. Use explicit IDs for machine-specific implementations. */
  default java.util.Set<String> supportedMachineIds() {
    return java.util.Set.of();
  }
}
