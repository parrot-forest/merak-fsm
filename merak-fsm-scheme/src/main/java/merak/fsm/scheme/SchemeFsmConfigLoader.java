package merak.fsm.scheme;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionType;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.EngineSecurityPolicy;
import parrot.lang.scheme.Printer;
import parrot.lang.scheme.Reader;
import parrot.lang.scheme.Value;

/**
 * Tiered Scheme configuration loader for Merak FSM supporting both L0 pure-data {@code .sexp}
 * files ({@link #loadDatum}) and L1 restricted computable {@code .ss} DSL files
 * ({@link #evalConfig}) with inline {@code scheme-ast} compilation and deterministic snapshots.
 */
public final class SchemeFsmConfigLoader {

  public record CanonicalSnapshot(String canonicalSexp, String sha256) {}

  private SchemeFsmConfigLoader() {}

  /** L0 DATA_ONLY: parses a static S-Expression FSM config with zero code evaluation. */
  public static FsmEngineRegistry.ManagedMachine<DynamicState> loadDatum(
      String name,
      String sexpText,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) {
    Objects.requireNonNull(sexpText, "sexpText");
    Value datum = Reader.readDatum(name, sexpText, EngineSecurityPolicy.dataOnly().resourceLimits());
    return buildFromSpecValue(datum, registry, scripts, runtime);
  }

  public static FsmEngineRegistry.ManagedMachine<DynamicState> loadDatum(
      Path file,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) throws IOException {
    return loadDatum(file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8),
        registry, scripts, runtime);
  }

  /** L1 RESTRICTED_PURE: evaluates a computable Scheme config DSL under {@link EngineSecurityPolicy}. */
  public static FsmEngineRegistry.ManagedMachine<DynamicState> evalConfig(
      String name,
      String schemeSource,
      EngineSecurityPolicy policy,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) {
    EngineSecurityPolicy effective = policy == null ? EngineSecurityPolicy.restrictedPure() : policy;
    Engine.Result evaluated = Engine.evaluateRestricted(name, schemeSource, effective);
    return buildFromSpecValue(evaluated.value, registry, scripts, runtime);
  }

  public static FsmEngineRegistry.ManagedMachine<DynamicState> evalConfig(
      Path file,
      EngineSecurityPolicy policy,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) throws IOException {
    return evalConfig(file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8),
        policy, registry, scripts, runtime);
  }

  /** Evaluates a computable config under {@code policy} and emits an auditable static snapshot + SHA-256. */
  public static CanonicalSnapshot snapshot(String name, String schemeSource, EngineSecurityPolicy policy) {
    EngineSecurityPolicy effective = policy == null ? EngineSecurityPolicy.restrictedPure() : policy;
    Engine.Result evaluated = Engine.evaluateRestricted(name, schemeSource, effective);
    String rendered = Printer.render(evaluated.value, false);
    return new CanonicalSnapshot(rendered, sha256Hex(rendered));
  }

  /** Renders an inline Scheme AST form list into canonical R6RS source text. */
  public static String renderAstForms(Value astForms) {
    StringBuilder sb = new StringBuilder();
    Value cursor = astForms;
    if (!(cursor instanceof Value.Pair)) {
      throw new IllegalArgumentException("scheme-ast expects a non-empty list of top-level Scheme forms");
    }
    while (cursor instanceof Value.Pair pair) {
      sb.append(Printer.render(pair.car(), false)).append('\n');
      cursor = pair.cdr();
    }
    if (cursor != Value.NIL) {
      throw new IllegalArgumentException("scheme-ast must be a proper list of forms");
    }
    return sb.toString();
  }

  @SuppressWarnings("unchecked")
  static FsmEngineRegistry.ManagedMachine<DynamicState> buildFromSpecValue(
      Value specVal,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) {
    Map<String, Value> rawTop = toRawAlist(specVal);
    Map<String, Object> spec = FsmSchemeCodec.toMap(specVal);
    String id = requireString(spec.get("id"), "spec.id");
    Object statesRaw = spec.get("states");
    if (!(statesRaw instanceof Map<?, ?> statesMap) || statesMap.isEmpty()) {
      throw new IllegalArgumentException("spec.states must be a non-empty alist");
    }
    if (statesMap.size() > DynamicState.MAX_STATES) {
      throw new IllegalArgumentException("At most " + DynamicState.MAX_STATES + " states are supported");
    }

    Map<String, DynamicState> nameToState = new LinkedHashMap<>();
    Map<DynamicState, String> stateToName = new LinkedHashMap<>();
    StateMachineBuilder<DynamicState, Map<String, Object>> builder =
        StateMachineBuilder.<DynamicState, Map<String, Object>>create(id, DynamicState.class)
            .actionHandler(new SchemeActionHandler(scripts, runtime))
            .conditionEvaluator(new SchemeConditionEvaluator(scripts, runtime));

    int idx = 0;
    for (Map.Entry<?, ?> entry : statesMap.entrySet()) {
      String stateName = String.valueOf(entry.getKey());
      DynamicState slot = DynamicState.values()[idx++];
      nameToState.put(stateName, slot);
      stateToName.put(slot, stateName);
      String kind = String.valueOf(entry.getValue()).toLowerCase();
      var sb = builder.state(slot);
      if ("initial".equals(kind)) sb.initial();
      else if ("final".equals(kind)) sb.finalState();
      sb.end();
    }

    Value rawTransitions = rawTop.get("transitions");
    if (rawTransitions instanceof Value.Pair) {
      int tIdx = 0;
      Value cursor = rawTransitions;
      while (cursor instanceof Value.Pair pair) {
        Value transVal = pair.car();
        Map<String, Value> rawT = toRawAlist(transVal);
        Map<String, Object> t = FsmSchemeCodec.toMap(transVal);
        DynamicState from = lookupState(nameToState, requireString(t.get("from"), "transition.from"));
        DynamicState to = lookupState(nameToState, requireString(t.get("to"), "transition.to"));
        var tb = builder.transition(from, to).id("t_" + (++tIdx));
        if (t.get("event") != null) tb.event(String.valueOf(t.get("event")));

        if (rawT.containsKey("condition")) {
          tb.when(parseCondition(id, tIdx, rawT.get("condition"), scripts));
        } else {
          tb.always();
        }
        if (rawT.containsKey("action")) {
          tb.action(parseAction(id, tIdx, rawT.get("action"), scripts));
        }
        tb.end();
        cursor = pair.cdr();
      }
    }

    StateMachineEngine<DynamicState, Map<String, Object>> engine = builder.build();
    return registry.register(new FsmEngineRegistry.ManagedMachine<>(id, engine, nameToState, stateToName));
  }

  private static ConditionDefinition parseCondition(
      String machineId, int tIdx, Value condVal, SchemeScriptRegistry scripts) {
    Map<String, Value> rawCond = toRawAlist(condVal);
    Map<String, Object> condMap = FsmSchemeCodec.toMap(condVal);
    String type = String.valueOf(condMap.getOrDefault("type", "always")).toLowerCase();
    return switch (type) {
      case "scheme" -> ConditionDefinition.builder()
          .conditionId("cond_" + tIdx)
          .type(ConditionType.COMPOSITE)
          .expression(requireString(condMap.get("script"), "condition.script"))
          .build();
      case "scheme-ast" -> {
        String source = renderAstForms(rawCond.get("ast"));
        String scriptId = machineId + "#cond_" + tIdx;
        scripts.register(scriptId, source);
        yield ConditionDefinition.builder()
            .conditionId("cond_" + tIdx)
            .type(ConditionType.COMPOSITE)
            .expression(scriptId)
            .build();
      }
      case "rule" -> ConditionDefinition.rule(requireString(condMap.get("expression"), "condition.expression"));
      default -> ConditionDefinition.always();
    };
  }

  private static ActionDefinition parseAction(
      String machineId, int tIdx, Value actVal, SchemeScriptRegistry scripts) {
    Map<String, Value> rawAct = toRawAlist(actVal);
    Map<String, Object> actMap = FsmSchemeCodec.toMap(actVal);
    String type = String.valueOf(actMap.getOrDefault("type", "scheme")).toLowerCase();
    String scriptRef;
    if ("scheme-ast".equals(type)) {
      String source = renderAstForms(rawAct.get("ast"));
      scriptRef = machineId + "#act_" + tIdx;
      scripts.register(scriptRef, source);
    } else {
      scriptRef = requireString(actMap.get("script"), "action.script");
    }
    Map<String, Object> params = new LinkedHashMap<>();
    if (actMap.get("params") instanceof Map<?, ?> p) {
      for (Map.Entry<?, ?> e : p.entrySet()) params.put(String.valueOf(e.getKey()), e.getValue());
    }
    params.put("script", scriptRef);
    return ActionDefinition.builder()
        .actionId("act_" + tIdx)
        .type(ActionType.FIXED)
        .handlerRef(SchemeActionHandler.HANDLER_ID)
        .params(params)
        .build();
  }

  private static Map<String, Value> toRawAlist(Value value) {
    Map<String, Value> map = new LinkedHashMap<>();
    Value cursor = value;
    while (cursor instanceof Value.Pair pair) {
      if (!(pair.car() instanceof Value.Pair entry)) {
        throw new IllegalArgumentException("Expected alist entry pair");
      }
      map.put(FsmSchemeCodec.asKey(entry.car()), entry.cdr());
      cursor = pair.cdr();
    }
    return map;
  }

  private static DynamicState lookupState(Map<String, DynamicState> map, String name) {
    DynamicState state = map.get(name);
    if (state == null) throw new IllegalArgumentException("Undefined state: " + name);
    return state;
  }

  private static String requireString(Object obj, String label) {
    if (obj == null) throw new IllegalArgumentException("Missing required field: " + label);
    return String.valueOf(obj);
  }

  private static String sha256Hex(String text) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception err) {
      throw new IllegalStateException(err);
    }
  }
}
