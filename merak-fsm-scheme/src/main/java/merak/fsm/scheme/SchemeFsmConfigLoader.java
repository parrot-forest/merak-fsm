package merak.fsm.scheme;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.definition.*;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionType;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.EngineSecurityPolicy;
import parrot.lang.scheme.Printer;
import parrot.lang.scheme.Reader;
import parrot.lang.scheme.Value;

/**
 * Tiered Scheme configuration loader for Merak FSM delegating 100% of state, transition, timeout,
 * entry/exit/during action, completion-delay, and priority compilation to the shared core {@link
 * StateMachineDocumentCompiler} (same compiler used by {@link JsonStateMachineCodec}).
 *
 * <p>Supports both:
 *
 * <ul>
 *   <li>L0 {@code DATA_ONLY} static {@code .sexp} ({@link #loadDatum} / {@link
 *       #loadDatumStringStates}) — zero code evaluation, inline {@code scheme-ast} strictly
 *       rejected;
 *   <li>L1 {@code RESTRICTED_PURE} computable {@code .ss} DSL ({@link #evalConfig} / {@link
 *       #evalConfigStringStates}) with inline {@code scheme-ast} compilation and SHA-256 snapshots.
 * </ul>
 */
public final class SchemeFsmConfigLoader {

  private static final String RAW_AST_KEY = "__merak_raw_ast__";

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
    Value datum =
        Reader.readDatum(name, sexpText, EngineSecurityPolicy.dataOnly().resourceLimits());
    return buildFromSpecValue(datum, registry, scripts, runtime, false);
  }

  public static FsmEngineRegistry.ManagedMachine<DynamicState> loadDatum(
      Path file, FsmEngineRegistry registry, SchemeScriptRegistry scripts, SchemeFsmRuntime runtime)
      throws IOException {
    return loadDatum(
        file.getFileName().toString(),
        Files.readString(file, StandardCharsets.UTF_8),
        registry,
        scripts,
        runtime);
  }

  /**
   * L0 DATA_ONLY compiling directly into stable {@code String} states (unbounded state count, zero
   * positional {@link DynamicState} slot dependency).
   */
  public static FsmEngineRegistry.ManagedMachine<String> loadDatumStringStates(
      String name,
      String sexpText,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) {
    Objects.requireNonNull(sexpText, "sexpText");
    Value datum =
        Reader.readDatum(name, sexpText, EngineSecurityPolicy.dataOnly().resourceLimits());
    return buildStringStateMachine(datum, registry, scripts, runtime, false);
  }

  /**
   * L1 RESTRICTED_PURE: evaluates a computable Scheme config DSL under {@link
   * EngineSecurityPolicy}.
   */
  public static FsmEngineRegistry.ManagedMachine<DynamicState> evalConfig(
      String name,
      String schemeSource,
      EngineSecurityPolicy policy,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) {
    EngineSecurityPolicy effective =
        policy == null ? EngineSecurityPolicy.restrictedPure() : policy;
    Engine.Result evaluated = Engine.evaluateRestricted(name, schemeSource, effective);
    return buildFromSpecValue(evaluated.value, registry, scripts, runtime, true);
  }

  public static FsmEngineRegistry.ManagedMachine<DynamicState> evalConfig(
      Path file,
      EngineSecurityPolicy policy,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime)
      throws IOException {
    return evalConfig(
        file.getFileName().toString(),
        Files.readString(file, StandardCharsets.UTF_8),
        policy,
        registry,
        scripts,
        runtime);
  }

  /** L1 RESTRICTED_PURE compiling directly into stable {@code String} states. */
  public static FsmEngineRegistry.ManagedMachine<String> evalConfigStringStates(
      String name,
      String schemeSource,
      EngineSecurityPolicy policy,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) {
    EngineSecurityPolicy effective =
        policy == null ? EngineSecurityPolicy.restrictedPure() : policy;
    Engine.Result evaluated = Engine.evaluateRestricted(name, schemeSource, effective);
    return buildStringStateMachine(evaluated.value, registry, scripts, runtime, true);
  }

  /**
   * Evaluates a computable config under {@code policy} and emits an auditable static snapshot +
   * SHA-256.
   */
  public static CanonicalSnapshot snapshot(
      String name, String schemeSource, EngineSecurityPolicy policy) {
    EngineSecurityPolicy effective =
        policy == null ? EngineSecurityPolicy.restrictedPure() : policy;
    Engine.Result evaluated = Engine.evaluateRestricted(name, schemeSource, effective);
    String rendered = Printer.render(evaluated.value, false);
    return new CanonicalSnapshot(rendered, sha256Hex(rendered));
  }

  /** Renders an inline Scheme AST form list into canonical R6RS source text. */
  public static String renderAstForms(Value astForms) {
    StringBuilder sb = new StringBuilder();
    Value cursor = astForms;
    if (!(cursor instanceof Value.Pair)) {
      throw new IllegalArgumentException(
          "scheme-ast expects a non-empty list of top-level Scheme forms");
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

  /**
   * Compiles a Scheme datum into a {@link StateMachineDefinition} using the shared core compiler.
   */
  public static StateMachineDefinition<String> parseDefinition(
      Value specVal, SchemeScriptRegistry scripts, boolean allowInlineAst) {
    Map<String, Object> ir = toCompilerIr(specVal);
    return StateMachineDocumentCompiler.compileStringStates(
        ir, schemeCompileOptions(scripts, allowInlineAst));
  }

  static FsmEngineRegistry.ManagedMachine<DynamicState> buildFromSpecValue(
      Value specVal,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime) {
    return buildFromSpecValue(specVal, registry, scripts, runtime, true);
  }

  static FsmEngineRegistry.ManagedMachine<DynamicState> buildFromSpecValue(
      Value specVal,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime,
      boolean allowInlineAst) {
    Map<String, Object> ir = toCompilerIr(specVal);
    Map<String, DynamicState> nameToState = new LinkedHashMap<>();
    Map<DynamicState, String> stateToName = new LinkedHashMap<>();
    AtomicInteger slotIdx = new AtomicInteger(0);

    StateMachineDefinition<DynamicState> def =
        StateMachineDocumentCompiler.compile(
            ir,
            DynamicState.class,
            stateName -> {
              int idx = slotIdx.getAndIncrement();
              if (idx >= DynamicState.MAX_STATES) {
                throw new IllegalArgumentException(
                    "At most "
                        + DynamicState.MAX_STATES
                        + " DynamicState slots are supported; use loadDatumStringStates for unbounded states");
              }
              DynamicState slot = DynamicState.values()[idx];
              nameToState.put(stateName, slot);
              stateToName.put(slot, stateName);
              return slot;
            },
            schemeCompileOptions(scripts, allowInlineAst));

    StateMachineEngine<DynamicState, Map<String, Object>> engine =
        StateMachineBuilder.<DynamicState, Map<String, Object>>fromDefinition(def)
            .actionHandler(new SchemeActionHandler(scripts, runtime))
            .conditionEvaluator(new SchemeConditionEvaluator(scripts, runtime))
            .build();
    return registry.register(
        new FsmEngineRegistry.ManagedMachine<>(
            def.getMachineId(), engine, nameToState, stateToName));
  }

  static FsmEngineRegistry.ManagedMachine<String> buildStringStateMachine(
      Value specVal,
      FsmEngineRegistry registry,
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime,
      boolean allowInlineAst) {
    StateMachineDefinition<String> def = parseDefinition(specVal, scripts, allowInlineAst);
    StateMachineEngine<String, Map<String, Object>> engine =
        StateMachineBuilder.<String, Map<String, Object>>fromDefinition(def)
            .actionHandler(new SchemeActionHandler(scripts, runtime))
            .conditionEvaluator(new SchemeConditionEvaluator(scripts, runtime))
            .build();
    return registry.registerStringMachine(def.getMachineId(), engine);
  }

  private static StateMachineDocumentCompiler.CompileOptions schemeCompileOptions(
      SchemeScriptRegistry scripts, boolean allowInlineAst) {
    AtomicInteger astSeq = new AtomicInteger(0);
    return new StateMachineDocumentCompiler.CompileOptions(
        (machineId, tIdx, type, rawCond) -> {
          if ("scheme".equals(type)) {
            String script = requireString(rawCond.get("script"), "condition.script");
            Map<String, Object> params = extractParams(rawCond.get("params"));
            params.put("script", script);
            return ConditionDefinition.builder()
                .conditionId("cond_" + tIdx)
                .type(ConditionType.COMPOSITE)
                .expression(script)
                .params(params)
                .build();
          }
          if ("scheme-ast".equals(type)) {
            if (!allowInlineAst) {
              throw new IllegalArgumentException(
                  "Inline scheme-ast condition is not allowed in L0 DATA_ONLY mode");
            }
            Object rawAst = rawCond.get(RAW_AST_KEY);
            if (!(rawAst instanceof Value astValue)) {
              throw new IllegalArgumentException("condition.ast must be a Scheme AST list");
            }
            String source = renderAstForms(astValue);
            String scriptId = machineId + "#cond_" + tIdx + "_" + astSeq.incrementAndGet();
            scripts.register(scriptId, source);
            Map<String, Object> params = extractParams(rawCond.get("params"));
            params.put("script", scriptId);
            return ConditionDefinition.builder()
                .conditionId("cond_" + tIdx)
                .type(ConditionType.COMPOSITE)
                .expression(scriptId)
                .params(params)
                .build();
          }
          return null;
        },
        (machineId, actionId, type, rawAct) -> {
          if ("scheme".equals(type)) {
            String scriptRef = requireString(rawAct.get("script"), "action.script");
            Map<String, Object> params = extractParams(rawAct.get("params"));
            params.put("script", scriptRef);
            return ActionDefinition.builder()
                .actionId(actionId)
                .type(ActionType.FIXED)
                .handlerRef(SchemeActionHandler.HANDLER_ID)
                .params(params)
                .description(
                    rawAct.get("description") == null
                        ? null
                        : String.valueOf(rawAct.get("description")))
                .build();
          }
          if ("scheme-ast".equals(type)) {
            if (!allowInlineAst) {
              throw new IllegalArgumentException(
                  "Inline scheme-ast action is not allowed in L0 DATA_ONLY mode");
            }
            Object rawAst = rawAct.get(RAW_AST_KEY);
            if (!(rawAst instanceof Value astValue)) {
              throw new IllegalArgumentException("action.ast must be a Scheme AST list");
            }
            String source = renderAstForms(astValue);
            String scriptRef = machineId + "#" + actionId + "_" + astSeq.incrementAndGet();
            scripts.register(scriptRef, source);
            Map<String, Object> params = extractParams(rawAct.get("params"));
            params.put("script", scriptRef);
            return ActionDefinition.builder()
                .actionId(actionId)
                .type(ActionType.FIXED)
                .handlerRef(SchemeActionHandler.HANDLER_ID)
                .params(params)
                .description(
                    rawAct.get("description") == null
                        ? null
                        : String.valueOf(rawAct.get("description")))
                .build();
          }
          return null;
        });
  }

  /**
   * Converts a Scheme datum alist into a normalized IR map while preserving raw {@link Value} AST
   * nodes under {@link #RAW_AST_KEY} whenever an object has an {@code ast} key.
   */
  @SuppressWarnings("unchecked")
  private static Map<String, Object> toCompilerIr(Value specVal) {
    Object converted = convertPreservingAst(specVal, 0);
    if (!(converted instanceof Map<?, ?> map)) {
      throw new IllegalArgumentException("Expected Scheme alist for FSM definition");
    }
    return (Map<String, Object>) map;
  }

  private static Object convertPreservingAst(Value value, int depth) {
    if (depth > 64) {
      throw new IllegalArgumentException("FSM Scheme document exceeds maximum nesting depth 64");
    }
    if (value instanceof Value.Pair) {
      if (FsmSchemeCodec.isAlist(value)) {
        Map<String, Object> map = new LinkedHashMap<>();
        Value cursor = value;
        while (cursor instanceof Value.Pair pair) {
          Value.Pair entry = (Value.Pair) pair.car();
          String key = FsmSchemeCodec.asKey(entry.car());
          Value rawVal = entry.cdr();
          if ("ast".equals(key)) {
            map.put(RAW_AST_KEY, rawVal);
          } else {
            map.put(key, convertPreservingAst(rawVal, depth + 1));
          }
          cursor = pair.cdr();
        }
        return map;
      }
      List<Object> list = new ArrayList<>();
      Value cursor = value;
      while (cursor instanceof Value.Pair pair) {
        list.add(convertPreservingAst(pair.car(), depth + 1));
        cursor = pair.cdr();
      }
      if (cursor != Value.NIL) {
        throw new IllegalArgumentException("Improper list in FSM Scheme definition");
      }
      return list;
    }
    return FsmSchemeCodec.toJava(value);
  }

  private static Map<String, Object> extractParams(Object raw) {
    Map<String, Object> out = new LinkedHashMap<>();
    if (raw instanceof Map<?, ?> p) {
      for (Map.Entry<?, ?> e : p.entrySet()) {
        out.put(String.valueOf(e.getKey()), e.getValue());
      }
    }
    return out;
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
