package merak.fsm.scheme;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.ConditionResult;
import merak.fsm.spi.ConditionType;
import parrot.lang.scheme.Value;

/**
 * {@link ConditionEvaluator} SPI implementation executing Scheme {@code (evaluate-condition
 * cond-meta ctx)}.
 *
 * <p>Registers under {@link ConditionType#COMPOSITE} so {@code merak-fsm-core}'s {@code
 * RuleConditionEvaluator} validator does not reject Scheme script references.
 */
public final class SchemeConditionEvaluator implements ConditionEvaluator<Map<String, Object>> {
  public static final String ENTRY_FUNCTION = "evaluate-condition";

  private final SchemeScriptRegistry scripts;
  private final SchemeFsmRuntime runtime;
  private final ConditionType conditionType;
  private final Set<String> machineIds;

  public SchemeConditionEvaluator(SchemeScriptRegistry scripts, SchemeFsmRuntime runtime) {
    this(scripts, runtime, ConditionType.COMPOSITE, Set.of());
  }

  public SchemeConditionEvaluator(
      SchemeScriptRegistry scripts,
      SchemeFsmRuntime runtime,
      ConditionType conditionType,
      Set<String> machineIds) {
    this.scripts = Objects.requireNonNull(scripts, "scripts");
    this.runtime = Objects.requireNonNull(runtime, "runtime");
    this.conditionType = Objects.requireNonNull(conditionType, "conditionType");
    this.machineIds = Set.copyOf(Objects.requireNonNull(machineIds, "machineIds"));
  }

  @Override
  public ConditionType supportedType() {
    return conditionType;
  }

  @Override
  public Set<String> supportedMachineIds() {
    return machineIds;
  }

  @Override
  public ConditionResult evaluate(ConditionDefinition condition, Map<String, Object> context) {
    String ref = resolveScriptRef(condition);
    SchemeScriptRegistry.ScriptEntry entry = scripts.resolve(ref);
    Map<String, Object> meta = new LinkedHashMap<>();
    meta.put("condition-id", condition.getConditionId());
    meta.put("expression", condition.getExpression());
    meta.put("params", condition.getParams() == null ? Map.of() : condition.getParams());

    Value raw =
        runtime.invokeFunction(
            entry,
            ENTRY_FUNCTION,
            List.of(
                FsmSchemeCodec.toScheme(meta),
                FsmSchemeCodec.toScheme(context == null ? Map.of() : context)));
    return decodeResult(raw);
  }

  private static String resolveScriptRef(ConditionDefinition condition) {
    if (condition.getParams() != null) {
      Object script = condition.getParams().get("script");
      if (script instanceof String s && !s.isBlank()) return s;
    }
    if (condition.getExpression() != null && !condition.getExpression().isBlank()) {
      return condition.getExpression();
    }
    throw new IllegalArgumentException("Scheme condition requires params.script or expression");
  }

  @SuppressWarnings("unchecked")
  private static ConditionResult decodeResult(Value raw) {
    if (raw instanceof Value.Bool b) {
      return b.value ? ConditionResult.satisfied() : ConditionResult.notSatisfied("scheme-false");
    }
    Map<String, Object> map = FsmSchemeCodec.toMap(raw);
    Object matchedObj =
        map.containsKey("matched")
            ? map.get("matched")
            : map.getOrDefault("satisfied", Boolean.FALSE);
    boolean matched = Boolean.TRUE.equals(matchedObj);
    String reason = map.get("reason") == null ? null : String.valueOf(map.get("reason"));
    String branch =
        map.get("matched-branch") == null ? null : String.valueOf(map.get("matched-branch"));
    Map<String, Object> extracted =
        map.get("extracted-data") instanceof Map<?, ?> m
            ? new LinkedHashMap<>((Map<String, Object>) m)
            : null;
    return ConditionResult.builder()
        .satisfied(matched)
        .confidence(matched ? 1.0 : 0.0)
        .matchedBranch(branch)
        .extractedData(extracted)
        .reason(reason)
        .build();
  }
}
