package merak.fsm.parrot;

import akka.actor.typed.Behavior;
import akka.actor.typed.PostStop;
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
 * Parrot JVM {@link ComponentSpi} exposing Merak FSM engines over Parrot Wire 1.0 (both JSON and
 * {@code +datum} S-Expression envelopes).
 *
 * <p>Owns an isolated bounded {@link FsmBlockingExecutor} (cleaned up on {@link PostStop}),
 * supports {@code BridgeAsk}, {@code BridgeDeliver}, {@code BridgeTell} (including async error
 * propagation when {@code replyTo} + {@code correlationId} are present), graceful {@link
 * #parrotDrain()}, and fail-closed per-deployment machine whitelisting.
 */
public final class FsmEngineComponent implements ComponentSpi {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final FsmEngineRegistry registry;
  private final FsmBlockingExecutor executor;
  private final boolean ownsExecutor;

  public FsmEngineComponent() {
    this(FsmEngineRegistry.shared(), new FsmBlockingExecutor(16), true);
  }

  public FsmEngineComponent(FsmEngineRegistry registry, FsmBlockingExecutor executor) {
    this(registry, executor, false);
  }

  private FsmEngineComponent(
      FsmEngineRegistry registry, FsmBlockingExecutor executor, boolean ownsExecutor) {
    this.registry = registry;
    this.executor = executor;
    this.ownsExecutor = ownsExecutor;
  }

  @Override
  public Behavior<Object> behavior(ComponentContext ctx) {
    Optional<Set<String>> allowedMachines = parseAllowedMachines(ctx.configJava().orElse(null));
    Optional<SchemeParrotPort> outbound = ctx.outboundPortJava();

    return Behaviors.setup(
        actorContext ->
            Behaviors.receive(Object.class)
                .onMessage(
                    Object.class,
                    msg -> {
                      if (msg instanceof BridgeActor.BridgeAsk ask) {
                        executor
                            .submit(
                                () ->
                                    FsmWireCodec.dispatch(
                                        registry, allowedMachines, ask.typeKey(), ask.payload()))
                            .whenComplete(
                                (reply, err) -> {
                                  if (err == null) {
                                    ask.replyTo()
                                        .tell(
                                            new BridgeActor.BridgeReplyOk(
                                                reply.typeKey(), reply.payload()));
                                  } else {
                                    FsmWireCodec.WireErrorException wire = asWireError(err);
                                    ask.replyTo()
                                        .tell(
                                            new BridgeActor.BridgeReplyErr(
                                                wire.code(), wire.detailJson()));
                                  }
                                });
                      } else if (msg instanceof BridgeActor.BridgeDeliver deliver) {
                        Optional<TraceParent> trace = toSchemeTrace(deliver.traceParent());
                        executor
                            .submit(
                                () ->
                                    FsmWireCodec.dispatch(
                                        registry,
                                        allowedMachines,
                                        deliver.typeKey(),
                                        deliver.payload()))
                            .whenComplete(
                                (reply, err) -> {
                                  if (err == null) {
                                    if (reply.replyTo() != null
                                        && reply.correlationId() != null
                                        && outbound.isPresent()) {
                                      boolean isDatum =
                                          reply.typeKey() != null
                                              && reply
                                                  .typeKey()
                                                  .endsWith(FsmWireCodec.DATUM_SUFFIX);
                                      byte[] wrapped =
                                          FsmWireCodec.wrapAsyncReply(
                                              reply.correlationId(),
                                              reply.typeKey(),
                                              reply.payload());
                                      String replyTypeKey =
                                          isDatum
                                              ? FsmWireCodec.TYPE_REPLY + FsmWireCodec.DATUM_SUFFIX
                                              : FsmWireCodec.TYPE_REPLY;
                                      outbound
                                          .get()
                                          .tell(
                                              reply.replyTo(),
                                              new SchemeMessage(replyTypeKey, wrapped, trace),
                                              trace);
                                    }
                                    deliver.replyTo().tell(BridgeActor.BridgeCompleted$.MODULE$);
                                  } else {
                                    FsmWireCodec.WireErrorException wire = asWireError(err);
                                    deliver
                                        .replyTo()
                                        .tell(
                                            new BridgeActor.BridgeReplyErr(
                                                wire.code(), wire.detailJson()));
                                  }
                                });
                      } else if (msg instanceof BridgeActor.BridgeTell tell) {
                        Optional<TraceParent> trace = toSchemeTrace(tell.traceParent());
                        executor
                            .submit(
                                () ->
                                    FsmWireCodec.dispatch(
                                        registry, allowedMachines, tell.typeKey(), tell.payload()))
                            .whenComplete(
                                (reply, err) -> {
                                  if (err == null) {
                                    if (reply.replyTo() != null
                                        && reply.correlationId() != null
                                        && outbound.isPresent()) {
                                      boolean isDatum =
                                          reply.typeKey() != null
                                              && reply
                                                  .typeKey()
                                                  .endsWith(FsmWireCodec.DATUM_SUFFIX);
                                      byte[] wrapped =
                                          FsmWireCodec.wrapAsyncReply(
                                              reply.correlationId(),
                                              reply.typeKey(),
                                              reply.payload());
                                      String replyTypeKey =
                                          isDatum
                                              ? FsmWireCodec.TYPE_REPLY + FsmWireCodec.DATUM_SUFFIX
                                              : FsmWireCodec.TYPE_REPLY;
                                      outbound
                                          .get()
                                          .tell(
                                              reply.replyTo(),
                                              new SchemeMessage(replyTypeKey, wrapped, trace),
                                              trace);
                                    }
                                  } else if (outbound.isPresent()) {
                                    FsmWireCodec.peekAsyncMeta(tell.typeKey(), tell.payload())
                                        .ifPresent(
                                            meta -> {
                                              FsmWireCodec.WireErrorException wire =
                                                  asWireError(err);
                                              byte[] wrappedErr =
                                                  FsmWireCodec.wrapAsyncError(
                                                      meta.correlationId(), wire, meta.isDatum());
                                              String replyTypeKey =
                                                  meta.isDatum()
                                                      ? FsmWireCodec.TYPE_REPLY
                                                          + FsmWireCodec.DATUM_SUFFIX
                                                      : FsmWireCodec.TYPE_REPLY;
                                              outbound
                                                  .get()
                                                  .tell(
                                                      meta.replyTo(),
                                                      new SchemeMessage(
                                                          replyTypeKey, wrappedErr, trace),
                                                      trace);
                                            });
                                  }
                                });
                      }
                      return Behaviors.same();
                    })
                .onSignal(
                    PostStop.class,
                    sig -> {
                      if (ownsExecutor) {
                        executor.close();
                      }
                      return Behaviors.same();
                    })
                .build());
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

  private static Optional<Set<String>> parseAllowedMachines(byte[] configBytes) {
    if (configBytes == null || configBytes.length == 0) return Optional.empty();
    String text = new String(configBytes, java.nio.charset.StandardCharsets.UTF_8).trim();
    if (text.isEmpty()) return Optional.empty();
    try {
      if (text.startsWith("(") || text.startsWith(";")) {
        var datum =
            Reader.readDatum(
                "fsm-config.sexp", text, EngineSecurityPolicy.dataOnly().resourceLimits());
        var map = FsmSchemeCodec.toMap(datum);
        if (!map.containsKey("allowedMachines")) return Optional.empty();
        Object allowed = map.get("allowedMachines");
        if (allowed instanceof java.util.List<?> list) {
          Set<String> set = new LinkedHashSet<>();
          for (Object item : list) {
            if (item == null)
              throw new IllegalArgumentException("allowedMachines contains null entry");
            set.add(String.valueOf(item));
          }
          return Optional.of(Set.copyOf(set));
        }
        throw new IllegalArgumentException("allowedMachines must be a list of strings");
      }
      JsonNode root = MAPPER.readTree(configBytes);
      if (root == null || !root.isObject()) {
        throw new IllegalArgumentException("FSM component config must be a JSON object");
      }
      if (!root.has("allowedMachines")) return Optional.empty();
      JsonNode allowed = root.get("allowedMachines");
      if (allowed == null || !allowed.isArray()) {
        throw new IllegalArgumentException("allowedMachines must be a JSON array of strings");
      }
      Set<String> set = new LinkedHashSet<>();
      for (JsonNode item : allowed) {
        if (!item.isTextual())
          throw new IllegalArgumentException("allowedMachines must contain only strings");
        set.add(item.asText());
      }
      return Optional.of(Set.copyOf(set));
    } catch (IllegalArgumentException bad) {
      throw bad;
    } catch (Exception err) {
      throw new IllegalArgumentException("Invalid FSM component config: " + err.getMessage(), err);
    }
  }
}
