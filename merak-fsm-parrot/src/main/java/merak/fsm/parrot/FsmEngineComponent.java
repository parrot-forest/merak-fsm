package merak.fsm.parrot;

import akka.actor.typed.Behavior;
import akka.actor.typed.javadsl.Behaviors;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import merak.fsm.scheme.FsmEngineRegistry;
import merak.fsm.scheme.FsmSchemeCodec;
import parrot.lang.scheme.EngineSecurityPolicy;
import parrot.lang.scheme.Reader;
import parrot.lang.scheme.akka.SchemeMessage;
import parrot.lang.scheme.akka.SchemeParrotPort;
import parrot.lang.scheme.akka.TraceParent;
import parrot.protocol.jvm.BridgeActor;
import parrot.protocol.jvm.CausalTrace;
import parrot.protocol.jvm.ComponentContext;
import parrot.protocol.jvm.ComponentSpi;

/**
 * Parrot JVM {@link ComponentSpi} exposing Merak FSM engines over Parrot Wire 1.0.
 *
 * <p>Supports {@code BridgeAsk}, {@code BridgeDeliver}, {@code BridgeTell}, graceful
 * {@link #parrotDrain()}, per-deployment machine whitelisting, and the {@code replyTo} +
 * {@code correlationId} async reply pattern for Erlang/Python callers.
 */
public final class FsmEngineComponent implements ComponentSpi {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final FsmEngineRegistry registry;
  private final FsmBlockingExecutor executor;

  public FsmEngineComponent() {
    this(FsmEngineRegistry.shared(), FsmBlockingExecutor.shared());
  }

  public FsmEngineComponent(FsmEngineRegistry registry, FsmBlockingExecutor executor) {
    this.registry = registry;
    this.executor = executor;
  }

  @Override
  public Behavior<Object> behavior(ComponentContext ctx) {
    Set<String> allowedMachines = parseAllowedMachines(ctx.configJava().orElse(null));
    Optional<SchemeParrotPort> outbound = ctx.outboundPortJava();

    return Behaviors.setup(actorContext -> Behaviors.receiveMessage(msg -> {
      if (msg instanceof BridgeActor.BridgeAsk ask) {
        executor.submit(() -> FsmWireCodec.dispatch(registry, allowedMachines, ask.typeKey(), ask.payload()))
            .whenComplete((reply, err) -> {
              if (err == null) {
                ask.replyTo().tell(new BridgeActor.BridgeReplyOk(reply.typeKey(), reply.payload()));
              } else {
                FsmWireCodec.WireErrorException wire = asWireError(err);
                ask.replyTo().tell(new BridgeActor.BridgeReplyErr(wire.code(), wire.detailJson()));
              }
            });
      } else if (msg instanceof BridgeActor.BridgeDeliver deliver) {
        Optional<TraceParent> trace = toSchemeTrace(deliver.traceParent());
        executor.submit(() -> FsmWireCodec.dispatch(registry, allowedMachines, deliver.typeKey(), deliver.payload()))
            .whenComplete((reply, err) -> {
              if (err == null) {
                if (reply.replyTo() != null && reply.correlationId() != null && outbound.isPresent()) {
                  byte[] wrapped = FsmWireCodec.wrapAsyncReply(
                      reply.correlationId(), reply.typeKey(), reply.payload());
                  outbound.get().tell(
                      reply.replyTo(), new SchemeMessage(FsmWireCodec.TYPE_REPLY, wrapped, trace), trace);
                }
                deliver.replyTo().tell(BridgeActor.BridgeCompleted$.MODULE$);
              } else {
                FsmWireCodec.WireErrorException wire = asWireError(err);
                deliver.replyTo().tell(new BridgeActor.BridgeReplyErr(wire.code(), wire.detailJson()));
              }
            });
      } else if (msg instanceof BridgeActor.BridgeTell tell) {
        Optional<TraceParent> trace = toSchemeTrace(tell.traceParent());
        executor.submit(() -> FsmWireCodec.dispatch(registry, allowedMachines, tell.typeKey(), tell.payload()))
            .whenComplete((reply, err) -> {
              if (err == null && reply.replyTo() != null && reply.correlationId() != null && outbound.isPresent()) {
                byte[] wrapped = FsmWireCodec.wrapAsyncReply(
                    reply.correlationId(), reply.typeKey(), reply.payload());
                outbound.get().tell(
                    reply.replyTo(), new SchemeMessage(FsmWireCodec.TYPE_REPLY, wrapped, trace), trace);
              }
            });
      }
      return Behaviors.same();
    }));
  }

  @Override
  public CompletableFuture<?> parrotDrain() {
    return executor.drainInFlight();
  }

  private static FsmWireCodec.WireErrorException asWireError(Throwable err) {
    Throwable cause = err.getCause() != null ? err.getCause() : err;
    if (cause instanceof FsmWireCodec.WireErrorException wire) return wire;
    return new FsmWireCodec.WireErrorException(
        FsmWireCodec.CODE_INTERNAL, "fsm.internal", false, cause.getMessage());
  }

  private static Optional<TraceParent> toSchemeTrace(scala.Option<CausalTrace.Parent> opt) {
    if (opt == null || opt.isEmpty()) return Optional.empty();
    CausalTrace.Parent parent = opt.get();
    return Optional.of(new TraceParent(parent.traceId(), parent.spanId()));
  }

  private static Set<String> parseAllowedMachines(byte[] configBytes) {
    if (configBytes == null || configBytes.length == 0) return Set.of();
    try {
      String text = new String(configBytes, java.nio.charset.StandardCharsets.UTF_8).trim();
      if (text.startsWith("(") || text.startsWith(";")) {
        var datum = Reader.readDatum("fsm-config.sexp", text, EngineSecurityPolicy.dataOnly().resourceLimits());
        var map = FsmSchemeCodec.toMap(datum);
        Object allowed = map.get("allowedMachines");
        if (allowed instanceof java.util.List<?> list) {
          Set<String> set = new LinkedHashSet<>();
          for (Object item : list) if (item != null) set.add(String.valueOf(item));
          return Set.copyOf(set);
        }
        return Set.of();
      }
      JsonNode root = MAPPER.readTree(configBytes);
      JsonNode allowed = root.get("allowedMachines");
      if (allowed == null || !allowed.isArray()) return Set.of();
      Set<String> set = new LinkedHashSet<>();
      for (JsonNode item : allowed) {
        if (item.isTextual()) set.add(item.asText());
      }
      return Set.copyOf(set);
    } catch (Exception ignored) {
      return Set.of();
    }
  }
}
