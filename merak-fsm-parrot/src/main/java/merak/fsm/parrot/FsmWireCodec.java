package merak.fsm.parrot;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import merak.fsm.core.StateMachineInstance;
import merak.fsm.core.TransitionResult;
import merak.fsm.exception.FSMException;
import merak.fsm.exception.InstanceNotFoundException;
import merak.fsm.exception.StateNotFoundException;
import merak.fsm.scheme.FsmEngineRegistry;
import merak.fsm.scheme.FsmSchemeCodec;
import parrot.lang.scheme.EngineSecurityPolicy;
import parrot.lang.scheme.Printer;
import parrot.lang.scheme.Reader;
import parrot.lang.scheme.Value;

/**
 * Wire 1.0 dual-protocol codec & dispatcher for {@code bin:merak.fsm.*#v1} (JSON) and {@code
 * bin:merak.fsm.*#v1+datum} (L0 S-Expression Datum) messages.
 */
public final class FsmWireCodec {
  public static final String DATUM_SUFFIX = "+datum";
  public static final String TYPE_CREATE = "bin:merak.fsm.Create#v1";
  public static final String TYPE_FIRE = "bin:merak.fsm.Fire#v1";
  public static final String TYPE_GET = "bin:merak.fsm.Get#v1";
  public static final String TYPE_TIMEOUT = "bin:merak.fsm.Timeout#v1";
  public static final String TYPE_SNAPSHOT = "bin:merak.fsm.Snapshot#v1";
  public static final String TYPE_TRANSITION = "bin:merak.fsm.Transition#v1";
  public static final String TYPE_REPLY = "bin:merak.Reply#v1";
  public static final int MAX_PAYLOAD_BYTES = (1024 * 1024) - 28;
  public static final int MAX_JSON_DEPTH = 64;

  // Wire error codes aligned with Parrot gateway error categories
  public static final int CODE_BAD_REQUEST = 400;
  public static final int CODE_FORBIDDEN = 403;
  public static final int CODE_NOT_FOUND = 404;
  public static final int CODE_CONFLICT = 409;
  public static final int CODE_INTERNAL = 500;

  private static final ObjectMapper MAPPER = new ObjectMapper();

  public record WireReply(String typeKey, byte[] payload, String correlationId, String replyTo) {}

  public static final class WireErrorException extends RuntimeException {
    private final int code;
    private final String errorId;
    private final boolean retryable;

    public WireErrorException(int code, String errorId, boolean retryable, String message) {
      super(message);
      this.code = code;
      this.errorId = errorId;
      this.retryable = retryable;
    }

    public int code() {
      return code;
    }

    public String detailJson() {
      try {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", errorId);
        body.put("retryable", retryable);
        body.put("message", getMessage() == null ? errorId : getMessage());
        return MAPPER.writeValueAsString(body);
      } catch (JsonProcessingException ignored) {
        return "{\"error\":\"" + errorId + "\",\"retryable\":" + retryable + "}";
      }
    }
  }

  private FsmWireCodec() {}

  public static WireReply dispatch(
      FsmEngineRegistry registry, Set<String> allowedMachines, String typeKey, byte[] payload) {
    Optional<Set<String>> opt =
        (allowedMachines == null || allowedMachines.isEmpty())
            ? Optional.empty()
            : Optional.of(allowedMachines);
    return dispatch(registry, opt, typeKey, payload);
  }

  public static WireReply dispatch(
      FsmEngineRegistry registry,
      Optional<Set<String>> allowedMachines,
      String typeKey,
      byte[] payload) {
    if (payload == null || payload.length > MAX_PAYLOAD_BYTES) {
      throw new WireErrorException(
          CODE_BAD_REQUEST,
          "merak.bad-request",
          false,
          "Payload missing or exceeds 1 MiB Wire budget");
    }
    boolean isDatum = typeKey != null && typeKey.endsWith(DATUM_SUFFIX);
    String baseTypeKey =
        isDatum ? typeKey.substring(0, typeKey.length() - DATUM_SUFFIX.length()) : typeKey;
    JsonNode root = isDatum ? parseDatumAsJson(baseTypeKey, payload) : parseJson(payload);
    String correlationId = textOrNull(root, "correlationId");
    String replyTo = textOrNull(root, "replyTo");
    JsonNode body = (replyTo != null && root.has("request")) ? root.get("request") : root;

    try {
      WireReply inner =
          switch (baseTypeKey) {
            case TYPE_CREATE -> handleCreate(registry, allowedMachines, body);
            case TYPE_FIRE -> handleFire(registry, allowedMachines, body);
            case TYPE_GET -> handleGet(registry, allowedMachines, body);
            case TYPE_TIMEOUT -> handleTimeout(registry, allowedMachines, body);
            default ->
                throw new WireErrorException(
                    CODE_BAD_REQUEST,
                    "merak.bad-request",
                    false,
                    "Unsupported FSM typeKey: " + typeKey);
          };
      if (isDatum) {
        return new WireReply(
            inner.typeKey() + DATUM_SUFFIX,
            encodeJsonBytesAsDatum(inner.payload()),
            correlationId,
            replyTo);
      }
      return new WireReply(inner.typeKey(), inner.payload(), correlationId, replyTo);
    } catch (WireErrorException wire) {
      throw wire;
    } catch (InstanceNotFoundException notFound) {
      throw new WireErrorException(
          CODE_NOT_FOUND, "fsm.instance-not-found", false, notFound.getMessage());
    } catch (StateNotFoundException badState) {
      throw new WireErrorException(
          CODE_BAD_REQUEST, "fsm.state-not-found", false, badState.getMessage());
    } catch (FSMException fsmErr) {
      String msg = fsmErr.getMessage() == null ? "" : fsmErr.getMessage();
      boolean conflict =
          msg.toLowerCase().contains("version") || msg.toLowerCase().contains("exists");
      boolean capacity =
          msg.toLowerCase().contains("capacity") || msg.toLowerCase().contains("limit");
      if (capacity) {
        throw new WireErrorException(CODE_CONFLICT, "fsm.capacity-exceeded", true, msg);
      }
      throw new WireErrorException(
          conflict ? CODE_CONFLICT : CODE_INTERNAL,
          conflict ? "fsm.version-conflict" : "fsm.error",
          conflict,
          msg);
    } catch (IllegalArgumentException badArg) {
      throw new WireErrorException(
          CODE_BAD_REQUEST, "merak.bad-request", false, badArg.getMessage());
    } catch (Exception other) {
      throw new WireErrorException(CODE_INTERNAL, "fsm.internal", false, other.getMessage());
    }
  }

  public static byte[] wrapAsyncReply(
      String correlationId, String innerTypeKey, byte[] innerPayload) {
    try {
      boolean isDatum = innerTypeKey != null && innerTypeKey.endsWith(DATUM_SUFFIX);
      if (isDatum) {
        String rawDatum = new String(innerPayload, StandardCharsets.UTF_8);
        Value bodyVal =
            Reader.readDatum(
                "async-reply", rawDatum, EngineSecurityPolicy.dataOnly().resourceLimits());
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("correlationId", correlationId);
        env.put("typeKey", innerTypeKey);
        env.put("ok", true);
        env.put("body", bodyVal);
        String rendered = Printer.render(FsmSchemeCodec.toScheme(env), false);
        byte[] out = rendered.getBytes(StandardCharsets.UTF_8);
        if (out.length > MAX_PAYLOAD_BYTES) {
          throw new WireErrorException(
              CODE_INTERNAL,
              "merak.payload-too-large",
              false,
              "Async datum reply exceeds 1 MiB Wire budget");
        }
        return out;
      }
      Map<String, Object> env = new LinkedHashMap<>();
      env.put("correlationId", correlationId);
      env.put("typeKey", innerTypeKey);
      env.put("ok", true);
      env.put("body", MAPPER.readTree(innerPayload));
      return encodeJson(env);
    } catch (WireErrorException wire) {
      throw wire;
    } catch (Exception err) {
      throw new IllegalStateException("Failed to wrap async reply", err);
    }
  }

  public static byte[] wrapAsyncError(String correlationId, WireErrorException error) {
    return wrapAsyncError(correlationId, error, false);
  }

  public static byte[] wrapAsyncError(
      String correlationId, WireErrorException error, boolean isDatum) {
    try {
      if (isDatum) {
        Map<String, Object> errMap = new LinkedHashMap<>();
        errMap.put("code", error.code());
        errMap.put("message", error.getMessage() == null ? "error" : error.getMessage());
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("correlationId", correlationId);
        env.put("ok", false);
        env.put("code", error.code());
        env.put("error", errMap);
        return Printer.render(FsmSchemeCodec.toScheme(env), false).getBytes(StandardCharsets.UTF_8);
      }
      Map<String, Object> env = new LinkedHashMap<>();
      env.put("correlationId", correlationId);
      env.put("ok", false);
      env.put("code", error.code());
      env.put("error", MAPPER.readTree(error.detailJson()));
      return encodeJson(env);
    } catch (Exception err) {
      return error.detailJson().getBytes(StandardCharsets.UTF_8);
    }
  }

  public record AsyncMeta(String correlationId, String replyTo, boolean isDatum) {}

  public static Optional<AsyncMeta> peekAsyncMeta(String typeKey, byte[] payload) {
    if (payload == null || payload.length == 0 || payload.length > MAX_PAYLOAD_BYTES) {
      return Optional.empty();
    }
    try {
      boolean isDatum = typeKey != null && typeKey.endsWith(DATUM_SUFFIX);
      String baseTypeKey =
          isDatum ? typeKey.substring(0, typeKey.length() - DATUM_SUFFIX.length()) : typeKey;
      JsonNode root = isDatum ? parseDatumAsJson(baseTypeKey, payload) : parseJson(payload);
      String correlationId = textOrNull(root, "correlationId");
      String replyTo = textOrNull(root, "replyTo");
      if (correlationId != null && replyTo != null) {
        return Optional.of(new AsyncMeta(correlationId, replyTo, isDatum));
      }
      return Optional.empty();
    } catch (Exception ignored) {
      return Optional.empty();
    }
  }

  private static WireReply handleCreate(
      FsmEngineRegistry registry, Optional<Set<String>> allowedMachines, JsonNode body) {
    String machineId = requireText(body, "machineId");
    String instanceId = requireText(body, "instanceId");
    Map<String, Object> ctx = toMap(body.get("context"));
    FsmEngineRegistry.ManagedMachine<?> machine =
        resolveMachine(registry, allowedMachines, machineId);
    return encodeSnapshot(machine, machine.create(instanceId, ctx));
  }

  private static WireReply handleFire(
      FsmEngineRegistry registry, Optional<Set<String>> allowedMachines, JsonNode body) {
    String machineId = requireText(body, "machineId");
    String instanceId = requireText(body, "instanceId");
    String eventId = textOrNull(body, "eventId");
    String event = requireText(body, "event");
    Map<String, Object> payload = toMap(body.get("payload"));
    FsmEngineRegistry.ManagedMachine<?> machine =
        resolveMachine(registry, allowedMachines, machineId);
    return executeFire(machine, instanceId, eventId, event, payload);
  }

  private static <S> WireReply executeFire(
      FsmEngineRegistry.ManagedMachine<S> machine,
      String instanceId,
      String eventId,
      String event,
      Map<String, Object> payload) {
    TransitionResult<S> res = machine.fire(instanceId, eventId, event, payload);
    StateMachineInstance<S, Map<String, Object>> latest = machine.getInstance(instanceId);
    return encodeTransition(machine, res, latest);
  }

  private static WireReply handleGet(
      FsmEngineRegistry registry, Optional<Set<String>> allowedMachines, JsonNode body) {
    String machineId = requireText(body, "machineId");
    String instanceId = requireText(body, "instanceId");
    FsmEngineRegistry.ManagedMachine<?> machine =
        resolveMachine(registry, allowedMachines, machineId);
    return executeGet(machine, instanceId);
  }

  private static <S> WireReply executeGet(
      FsmEngineRegistry.ManagedMachine<S> machine, String instanceId) {
    StateMachineInstance<S, Map<String, Object>> inst = machine.getInstance(instanceId);
    if (inst == null) {
      throw new WireErrorException(
          CODE_NOT_FOUND, "fsm.instance-not-found", false, "instance " + instanceId + " not found");
    }
    return encodeSnapshot(machine, inst);
  }

  private static WireReply handleTimeout(
      FsmEngineRegistry registry, Optional<Set<String>> allowedMachines, JsonNode body) {
    String machineId = requireText(body, "machineId");
    String instanceId = requireText(body, "instanceId");
    Long expectedVersion =
        body.hasNonNull("expectedVersion") ? body.get("expectedVersion").asLong() : null;
    String expectedState = textOrNull(body, "expectedState");
    FsmEngineRegistry.ManagedMachine<?> machine =
        resolveMachine(registry, allowedMachines, machineId);
    return executeTimeout(machine, instanceId, expectedVersion, expectedState);
  }

  private static <S> WireReply executeTimeout(
      FsmEngineRegistry.ManagedMachine<S> machine,
      String instanceId,
      Long expectedVersion,
      String expectedState) {
    TransitionResult<S> res = machine.handleTimeout(instanceId, expectedVersion, expectedState);
    StateMachineInstance<S, Map<String, Object>> latest = machine.getInstance(instanceId);
    return encodeTransition(machine, res, latest);
  }

  private static FsmEngineRegistry.ManagedMachine<?> resolveMachine(
      FsmEngineRegistry registry, Optional<Set<String>> allowedMachines, String machineId) {
    if (allowedMachines != null
        && allowedMachines.isPresent()
        && !allowedMachines.get().contains(machineId)) {
      throw new WireErrorException(
          CODE_FORBIDDEN, "merak.forbidden", false, "Machine not permitted: " + machineId);
    }
    return registry
        .find(machineId)
        .orElseThrow(
            () ->
                new WireErrorException(
                    CODE_NOT_FOUND,
                    "fsm.machine-not-found",
                    false,
                    "Unknown machine: " + machineId));
  }

  @SuppressWarnings("unchecked")
  private static <S> WireReply encodeSnapshot(
      FsmEngineRegistry.ManagedMachine<S> machine,
      StateMachineInstance<?, Map<String, Object>> inst) {
    StateMachineInstance<S, Map<String, Object>> typed =
        (StateMachineInstance<S, Map<String, Object>>) inst;
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("machineId", typed.getMachineId());
    out.put("instanceId", typed.getInstanceId());
    out.put("state", machine.formatState(typed.getCurrentState()));
    out.put("status", typed.getStatus() == null ? null : typed.getStatus().name());
    out.put("version", typed.getVersion());
    out.put("outputs", typed.getOutputs() == null ? List.of() : typed.getOutputs());
    out.put("context", typed.getContext() == null ? Map.of() : typed.getContext());
    return new WireReply(TYPE_SNAPSHOT, encodeJson(out), null, null);
  }

  private static <S> WireReply encodeTransition(
      FsmEngineRegistry.ManagedMachine<S> machine,
      TransitionResult<S> res,
      StateMachineInstance<S, Map<String, Object>> latest) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("transitioned", res.isTransitioned());
    out.put("completed", res.isCompleted());
    out.put("duplicate", res.isDuplicate());
    out.put("fromState", machine.formatState(res.getFromState()));
    out.put("toState", machine.formatState(res.getToState()));
    out.put("outputs", res.getOutputs() == null ? List.of() : res.getOutputs());
    if (res.getErrorMessage() != null) out.put("error", res.getErrorMessage());
    if (latest != null) {
      out.put("status", latest.getStatus() == null ? null : latest.getStatus().name());
      out.put("version", latest.getVersion());
      out.put("context", latest.getContext() == null ? Map.of() : latest.getContext());
    }
    return new WireReply(TYPE_TRANSITION, encodeJson(out), null, null);
  }

  private static JsonNode parseDatumAsJson(String name, byte[] bytes) {
    try {
      String text = new String(bytes, StandardCharsets.UTF_8);
      Value datum = Reader.readDatum(name, text, EngineSecurityPolicy.dataOnly().resourceLimits());
      Map<String, Object> map = FsmSchemeCodec.toMap(datum);
      return MAPPER.valueToTree(map);
    } catch (WireErrorException wire) {
      throw wire;
    } catch (Exception err) {
      throw new WireErrorException(
          CODE_BAD_REQUEST,
          "merak.bad-request",
          false,
          "Invalid Scheme datum: " + err.getMessage());
    }
  }

  private static byte[] encodeJsonBytesAsDatum(byte[] jsonBytes) {
    try {
      @SuppressWarnings("unchecked")
      Map<String, Object> map = MAPPER.readValue(jsonBytes, LinkedHashMap.class);
      String rendered = Printer.render(FsmSchemeCodec.toScheme(map), false);
      byte[] out = rendered.getBytes(StandardCharsets.UTF_8);
      if (out.length > MAX_PAYLOAD_BYTES) {
        throw new WireErrorException(
            CODE_INTERNAL,
            "merak.payload-too-large",
            false,
            "Datum reply exceeds 1 MiB Wire budget");
      }
      return out;
    } catch (WireErrorException wire) {
      throw wire;
    } catch (Exception err) {
      throw new WireErrorException(CODE_INTERNAL, "fsm.encode", false, err.getMessage());
    }
  }

  private static JsonNode parseJson(byte[] bytes) {
    try {
      JsonNode node = MAPPER.readTree(bytes);
      if (node == null || !node.isObject()) {
        throw new WireErrorException(
            CODE_BAD_REQUEST, "merak.bad-request", false, "JSON object required");
      }
      checkDepth(node, 0);
      return node;
    } catch (WireErrorException wire) {
      throw wire;
    } catch (Exception err) {
      throw new WireErrorException(
          CODE_BAD_REQUEST, "merak.bad-request", false, "Invalid JSON: " + err.getMessage());
    }
  }

  private static void checkDepth(JsonNode node, int depth) {
    if (depth > MAX_JSON_DEPTH) {
      throw new WireErrorException(
          CODE_BAD_REQUEST, "merak.bad-request", false, "JSON nesting exceeds " + MAX_JSON_DEPTH);
    }
    if (node.isObject() || node.isArray()) {
      for (JsonNode child : node) checkDepth(child, depth + 1);
    }
  }

  private static byte[] encodeJson(Object value) {
    try {
      byte[] bytes = MAPPER.writeValueAsBytes(value);
      if (bytes.length > MAX_PAYLOAD_BYTES) {
        throw new WireErrorException(
            CODE_INTERNAL, "merak.payload-too-large", false, "Reply exceeds 1 MiB Wire budget");
      }
      return bytes;
    } catch (WireErrorException wire) {
      throw wire;
    } catch (JsonProcessingException err) {
      throw new WireErrorException(CODE_INTERNAL, "fsm.encode", false, err.getMessage());
    }
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> toMap(JsonNode node) {
    if (node == null || node.isNull()) return Map.of();
    if (!node.isObject()) {
      throw new WireErrorException(
          CODE_BAD_REQUEST, "merak.bad-request", false, "Expected JSON object");
    }
    return MAPPER.convertValue(node, LinkedHashMap.class);
  }

  private static String requireText(JsonNode node, String field) {
    String value = textOrNull(node, field);
    if (value == null || value.isBlank()) {
      throw new WireErrorException(
          CODE_BAD_REQUEST, "merak.bad-request", false, "Missing required field: " + field);
    }
    return value;
  }

  private static String textOrNull(JsonNode node, String field) {
    JsonNode child = node.get(field);
    return (child != null && child.isTextual()) ? child.asText() : null;
  }
}
