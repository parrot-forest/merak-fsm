package merak.fsm.action;

import merak.fsm.definition.ActionDefinition;
import merak.fsm.spi.ActionHandler;
import merak.fsm.spi.ActionType;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author zshuo336@gmail.com
 *
 * Action Executor - Executes actions using registered handlers
 *
 * @param <C> Context type
 */
@Slf4j
public class ActionExecutor<C> {

    private final Map<ActionType, ActionHandler<C>> handlerMap = new HashMap<>();

    /**
     * Register an action handler
     *
     * @param handler handler to register
     */
    public void registerHandler(ActionHandler<C> handler) {
        handlerMap.put(handler.supportedType(), handler);
        log.info("Registered ActionHandler: type={}, handler={}", handler.supportedType(), handler.getClass().getName());
    }

    /**
     * Execute a list of actions
     *
     * @param actions actions to execute
     * @param context current context
     * @return combined result
     */
    public ActionResult execute(List<ActionDefinition> actions, C context) {
        if (actions == null || actions.isEmpty()) {
            return ActionResult.success();
        }

        List<String> allOutputs = new ArrayList<>();
        Map<String, Object> allUpdates = new HashMap<>();

        for (ActionDefinition action : actions) {
            try {
                ActionResult result = executeOne(action, context);
                log.info("Action executeOne result: actionId={}, type={}, success={}",
                    action.getActionId(), action.getType(), result.isSuccess());

                if (!result.isSuccess()) {
                    log.warn("Action failed: actionId={}, error={}", action.getActionId(), result.getErrorMessage());
                    return result;
                }

                // Collect outputs
                if (result.getOutputs() != null) {
                    allOutputs.addAll(result.getOutputs());
                }

                // Collect and IMMEDIATELY apply context updates
                // This ensures subsequent actions can access previous action's results
                if (result.getContextUpdates() != null && !result.getContextUpdates().isEmpty()) {
                    allUpdates.putAll(result.getContextUpdates());

                    // Apply updates to context immediately for next action to use
                    applyUpdatesToContext(context, result.getContextUpdates());
                    log.debug("Applied context updates from action {}: {}",
                            action.getActionId(), result.getContextUpdates().keySet());
                }

                // Check if should skip remaining
                if (result.isSkipRemaining()) {
                    log.info("Skipping remaining actions after: actionId={}", action.getActionId());
                    break;
                }

            } catch (Exception e) {
                log.error("Action execution error: actionId={}", action.getActionId(), e);
                return ActionResult.fail("Action execution error: " + e.getMessage(), e);
            }
        }

        return ActionResult.builder()
                .success(true)
                .outputs(allOutputs)
                .contextUpdates(allUpdates)
                .build();
    }

    /**
     * Execute a single action
     *
     * @param action  action to execute
     * @param context current context
     * @return result
     */
    public ActionResult executeOne(ActionDefinition action, C context) {
        ActionHandler<C> handler = handlerMap.get(action.getType());

        if (handler == null) {
            log.error("No handler registered for action type: {}", action.getType());
            return ActionResult.fail("No handler for action type: " + action.getType());
        }

        log.debug("Executing action: actionId={}, type={}, handlerRef={}",
                action.getActionId(), action.getType(), action.getHandlerRef());

        long startTime = System.currentTimeMillis();
        ActionResult result = handler.execute(action, context);
        long cost = System.currentTimeMillis() - startTime;

        log.info("Action executed: actionId={}, type={}, success={}, cost={}ms",
                action.getActionId(), action.getType(), result.isSuccess(), cost);

        return result;
    }

    /**
     * Check if a handler is registered for the given type
     *
     * @param type action type
     * @return true if handler exists
     */
    public boolean hasHandler(ActionType type) {
        return handlerMap.containsKey(type);
    }

    /**
     * Apply context updates to the context object
     * This enables chaining of actions where one action's output becomes another's input
     *
     * @param context the context to update
     * @param updates the updates to apply
     */
    @SuppressWarnings("unchecked")
    private void applyUpdatesToContext(C context, Map<String, Object> updates) {
        if (context instanceof Map) {
            ((Map<String, Object>) context).putAll(updates);
        } else {
            // For non-Map contexts, log a warning
            // In practice, FSM contexts are typically Map<String, Object>
            log.warn("Cannot apply context updates: context is not a Map type, context class: {}",
                    context.getClass().getName());
        }
    }
}
