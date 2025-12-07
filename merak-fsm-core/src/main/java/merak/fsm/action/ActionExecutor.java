package merak.fsm.action;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import merak.fsm.core.ContextValues;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.spi.*;

/**
 * Sequential action dispatch with explicit identities and lossless partial-failure results.
 *
 * @author zshuo336@gmail.com
 */
public class ActionExecutor<C> {
  private final Map<ActionType, Map<String, ActionHandler<C>>> handlers = new ConcurrentHashMap<>();
  private final ContextAdapter<C> adapter;
  private boolean frozen;

  public synchronized void freeze() {
    frozen = true;
  }

  public ActionExecutor() {
    this(ContextValues.mapAdapter());
  }

  public ActionExecutor(ContextAdapter<C> adapter) {
    this.adapter = Objects.requireNonNull(adapter);
  }

  public synchronized void registerHandler(ActionHandler<C> handler) {
    if (frozen) throw new IllegalStateException("Action bindings are frozen");
    Objects.requireNonNull(handler, "handler");
    Objects.requireNonNull(handler.supportedType(), "supportedType");
    String id = handler.getHandlerId();
    if (id == null || id.isBlank()) id = handler.getClass().getName();
    var bindings =
        handlers.computeIfAbsent(handler.supportedType(), type -> new ConcurrentHashMap<>());
    if (bindings.putIfAbsent(id, handler) != null)
      throw new IllegalArgumentException("Duplicate action handler ID: " + id);
  }

  private ActionHandler<C> resolve(ActionDefinition action) {
    var bindings = handlers.getOrDefault(action.getType(), Map.of());
    String ref = action.getHandlerRef();
    if (ref != null) {
      var direct = bindings.get(ref);
      if (direct != null) return direct;
      String name = ref.startsWith("@") ? ref.substring(1) : ref;
      int separator = name.indexOf('.');
      if (separator >= 0) name = name.substring(0, separator);
      direct = bindings.get(name);
      if (direct != null) return direct;
    }
    if (bindings.size() == 1) return bindings.values().iterator().next();
    throw new IllegalArgumentException(
        "Missing or ambiguous handler: " + action.getType() + "/" + ref);
  }

  public boolean hasHandler(ActionType type) {
    return type == ActionType.NOOP
        || type != null && !handlers.getOrDefault(type, Map.of()).isEmpty();
  }

  public void validateActions(List<ActionDefinition> actions) {
    for (var action : actions) if (action.getType() != ActionType.NOOP) resolve(action);
  }

  public ActionResult executeOne(ActionDefinition action, C context) {
    try {
      Objects.requireNonNull(action, "action");
      if (action.getType() == ActionType.NOOP) return ActionResult.success();
      ActionResult result =
          resolve(action).execute(merak.fsm.definition.DefinitionSnapshots.action(action), context);
      return result == null ? ActionResult.fail("Handler returned null") : result;
    } catch (Exception ex) {
      return ActionResult.fail("Action execution error: " + ex.getMessage(), ex);
    }
  }

  public ActionResult execute(List<ActionDefinition> actions, C context) {
    if (actions == null || actions.isEmpty()) return ActionResult.success();
    var outputs = new ArrayList<String>();
    var updates = new LinkedHashMap<String, Object>();
    var completed = new ArrayList<String>();
    for (var action : actions) {
      var result = executeOne(action, context);
      if (result.getOutputs() != null) outputs.addAll(result.getOutputs());
      try {
        if (result.getContextUpdates() != null && !result.getContextUpdates().isEmpty()) {
          if (result.getContextUpdates().containsKey("outputFrames")
              || result.getContextUpdates().containsKey("outputHistory"))
            throw new IllegalArgumentException(
                "Output metadata must be returned via ActionResult.outputs");
          adapter.apply(context, result.getContextUpdates());
          updates.putAll(result.getContextUpdates());
        }
      } catch (RuntimeException ex) {
        result = ActionResult.fail("Context update failed: " + ex.getMessage(), ex);
      }
      if (result.isSuccess()) completed.add(action.getActionId());
      if (!result.isSuccess() || result.isSkipRemaining()) {
        return ActionResult.builder()
            .success(result.isSuccess())
            .outputs(outputs)
            .contextUpdates(updates)
            .completedActionIds(completed)
            .errorMessage(result.getErrorMessage())
            .exception(result.getException())
            .skipRemaining(result.isSkipRemaining())
            .build();
      }
    }
    return ActionResult.builder()
        .success(true)
        .outputs(outputs)
        .contextUpdates(updates)
        .completedActionIds(completed)
        .build();
  }
}
