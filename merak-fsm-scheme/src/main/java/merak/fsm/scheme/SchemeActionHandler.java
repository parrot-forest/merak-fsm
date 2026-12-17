package merak.fsm.scheme;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import merak.fsm.action.ActionResult;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.spi.ActionHandler;
import merak.fsm.spi.ActionType;
import parrot.lang.scheme.Value;

/**
 * {@link ActionHandler} SPI implementation executing Scheme {@code (execute-action action-meta
 * ctx)}.
 */
public final class SchemeActionHandler implements ActionHandler<Map<String, Object>> {
  public static final String HANDLER_ID = "scheme";
  public static final String ENTRY_FUNCTION = "execute-action";

  private final SchemeScriptRegistry scripts;
  private final SchemeFsmRuntime runtime;
  private final ActionType actionType;
  private final String handlerId;
  private final Set<String> machineIds;

  public SchemeActionHandler(SchemeScriptRegistry scripts, SchemeFsmRuntime runtime) {
    this(scripts, runtime, ActionType.FIXED, HANDLER_ID, Set.of());
  }

  public SchemeActionHandler(
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime,
      ActionType actionType,
      String handlerId,
      Set<String> machineIds) {
    this.scripts = Objects.requireNonNull(scripts, "scripts");
    this.runtime = Objects.requireNonNull(runtime, "runtime");
    this.actionType = Objects.requireNonNull(actionType, "actionType");
    this.handlerId = Objects.requireNonNull(handlerId, "handlerId");
    this.machineIds = Set.copyOf(Objects.requireNonNull(machineIds, "machineIds"));
  }

  @Override
  public ActionType supportedType() {
    return actionType;
  }

  @Override
  public String getHandlerId() {
    return handlerId;
  }

  @Override
  public Set<String> supportedMachineIds() {
    return machineIds;
  }

  @Override
  public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
    try {
      String ref = resolveScriptRef(action);
      SchemeScriptRegistry.ScriptEntry entry = scripts.resolve(ref);
      Map<String, Object> meta = new LinkedHashMap<>();
      meta.put("action-id", action.getActionId());
      meta.put("handler-ref", action.getHandlerRef());
      meta.put("params", action.getParams() == null ? Map.of() : action.getParams());

      Value raw =
          runtime.invokeFunction(
              entry,
              ENTRY_FUNCTION,
              List.of(
                  FsmSchemeCodec.toScheme(meta),
                  FsmSchemeCodec.toScheme(context == null ? Map.of() : context)));
      return decodeResult(raw);
    } catch (Exception error) {
      return ActionResult.fail(error.getMessage(), error);
    }
  }

  private static String resolveScriptRef(ActionDefinition action) {
    if (action.getParams() != null) {
      Object script = action.getParams().get("script");
      if (script instanceof String s && !s.isBlank()) return s;
    }
    if (action.getHandlerRef() != null && !action.getHandlerRef().isBlank()) {
      return action.getHandlerRef();
    }
    throw new IllegalArgumentException("Scheme action requires params.script or handlerRef");
  }

  @SuppressWarnings("unchecked")
  private static ActionResult decodeResult(Value raw) {
    if (raw instanceof Value.Bool b) {
      return b.value ? ActionResult.success() : ActionResult.fail("Scheme action returned #f");
    }
    if (raw == Value.UNSPECIFIED || raw == Value.NIL) {
      return ActionResult.success();
    }
    Map<String, Object> map = FsmSchemeCodec.toMap(raw);
    Object okObj = map.getOrDefault("ok", Boolean.TRUE);
    boolean ok = !(Boolean.FALSE.equals(okObj));
    if (!ok) {
      String err =
          map.get("error") == null ? "Scheme action failed" : String.valueOf(map.get("error"));
      return ActionResult.fail(err);
    }
    List<String> outputs = new ArrayList<>();
    Object rawOutputs = map.get("outputs");
    if (rawOutputs instanceof List<?> list) {
      for (Object item : list) outputs.add(String.valueOf(item));
    }
    Map<String, Object> updates = new LinkedHashMap<>();
    Object rawUpdates = map.get("context-updates");
    if (rawUpdates instanceof Map<?, ?> u) {
      for (Map.Entry<?, ?> e : u.entrySet()) {
        updates.put(String.valueOf(e.getKey()), e.getValue());
      }
    }
    return ActionResult.builder().success(true).outputs(outputs).contextUpdates(updates).build();
  }
}
