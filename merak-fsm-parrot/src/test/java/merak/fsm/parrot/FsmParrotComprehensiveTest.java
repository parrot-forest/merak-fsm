package merak.fsm.parrot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import akka.actor.typed.ActorRef;
import akka.actor.typed.ActorSystem;
import akka.actor.typed.javadsl.AskPattern;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.scheme.FsmEngineRegistry;
import org.junit.jupiter.api.Test;
import parrot.lang.scheme.akka.ReceptionEvent;
import parrot.lang.scheme.akka.SchemeMessage;
import parrot.lang.scheme.akka.SchemeParrotPort;
import parrot.lang.scheme.akka.TraceParent;
import parrot.protocol.jvm.BridgeActor;
import parrot.protocol.jvm.CausalTrace;
import parrot.protocol.jvm.ComponentContext;
import scala.Option;

class FsmParrotComprehensiveTest {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  enum S {
    A,
    B
  }

  @Test
  void wireCodecCoversAllErrorBranchesLimitsAndTimeout() throws Exception {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    StateMachineEngine<S, Map<String, Object>> engine =
        StateMachineBuilder.<S, Map<String, Object>>create("m", S.class)
            .state(S.A)
            .initial()
            .timeout(Duration.ofSeconds(1), S.B)
            .end()
            .state(S.B)
            .finalState()
            .end()
            .transition(S.A, S.B)
            .event("go")
            .always()
            .end()
            .build();
    registry.registerEnumMachine("m", S.class, engine);

    // Null & >1 MiB payload
    assertThrows(
        FsmWireCodec.WireErrorException.class,
        () -> FsmWireCodec.dispatch(registry, Set.of(), FsmWireCodec.TYPE_GET, null));
    assertThrows(
        FsmWireCodec.WireErrorException.class,
        () ->
            FsmWireCodec.dispatch(
                registry,
                Set.of(),
                FsmWireCodec.TYPE_GET,
                new byte[FsmWireCodec.MAX_PAYLOAD_BYTES + 1]));

    // Invalid JSON, non-object JSON, deep JSON > 64
    assertThrows(
        FsmWireCodec.WireErrorException.class,
        () ->
            FsmWireCodec.dispatch(
                registry,
                Set.of(),
                FsmWireCodec.TYPE_GET,
                "{bad".getBytes(StandardCharsets.UTF_8)));
    assertThrows(
        FsmWireCodec.WireErrorException.class,
        () ->
            FsmWireCodec.dispatch(
                registry,
                Set.of(),
                FsmWireCodec.TYPE_GET,
                "[1,2]".getBytes(StandardCharsets.UTF_8)));
    String deep = "{\"a\":".repeat(70) + "1" + "}".repeat(70);
    assertThrows(
        FsmWireCodec.WireErrorException.class,
        () ->
            FsmWireCodec.dispatch(
                registry, Set.of(), FsmWireCodec.TYPE_GET, deep.getBytes(StandardCharsets.UTF_8)));

    // Unsupported typeKey & missing fields
    assertThrows(
        FsmWireCodec.WireErrorException.class,
        () ->
            FsmWireCodec.dispatch(
                registry, Set.of(), "bin:unknown#v1", "{}".getBytes(StandardCharsets.UTF_8)));
    assertThrows(
        FsmWireCodec.WireErrorException.class,
        () ->
            FsmWireCodec.dispatch(
                registry,
                Set.of(),
                FsmWireCodec.TYPE_CREATE,
                "{\"machineId\":\"m\"}".getBytes(StandardCharsets.UTF_8)));

    // Unknown machine & unknown instance
    FsmWireCodec.WireErrorException noMachine =
        assertThrows(
            FsmWireCodec.WireErrorException.class,
            () ->
                FsmWireCodec.dispatch(
                    registry,
                    Set.of(),
                    FsmWireCodec.TYPE_GET,
                    "{\"machineId\":\"unknown\",\"instanceId\":\"i1\"}"
                        .getBytes(StandardCharsets.UTF_8)));
    assertEquals(FsmWireCodec.CODE_NOT_FOUND, noMachine.code());

    FsmWireCodec.WireErrorException noInst =
        assertThrows(
            FsmWireCodec.WireErrorException.class,
            () ->
                FsmWireCodec.dispatch(
                    registry,
                    Set.of(),
                    FsmWireCodec.TYPE_GET,
                    "{\"machineId\":\"m\",\"instanceId\":\"missing\"}"
                        .getBytes(StandardCharsets.UTF_8)));
    assertEquals(FsmWireCodec.CODE_NOT_FOUND, noInst.code());
    assertTrue(noInst.detailJson().contains("fsm.instance-not-found"));

    // Create + duplicate create conflict + Get + Timeout (before deadline -> not transitioned)
    FsmWireCodec.dispatch(
        registry,
        Set.of(),
        FsmWireCodec.TYPE_CREATE,
        "{\"machineId\":\"m\",\"instanceId\":\"i1\"}".getBytes(StandardCharsets.UTF_8));
    FsmWireCodec.WireErrorException dupCreate =
        assertThrows(
            FsmWireCodec.WireErrorException.class,
            () ->
                FsmWireCodec.dispatch(
                    registry,
                    Set.of(),
                    FsmWireCodec.TYPE_CREATE,
                    "{\"machineId\":\"m\",\"instanceId\":\"i1\"}"
                        .getBytes(StandardCharsets.UTF_8)));
    assertEquals(FsmWireCodec.CODE_CONFLICT, dupCreate.code());

    FsmWireCodec.WireReply got =
        FsmWireCodec.dispatch(
            registry,
            Set.of(),
            FsmWireCodec.TYPE_GET,
            "{\"machineId\":\"m\",\"instanceId\":\"i1\"}".getBytes(StandardCharsets.UTF_8));
    assertEquals("A", MAPPER.readTree(got.payload()).get("state").asText());

    FsmWireCodec.WireReply tReply =
        FsmWireCodec.dispatch(
            registry,
            Set.of(),
            FsmWireCodec.TYPE_TIMEOUT,
            "{\"machineId\":\"m\",\"instanceId\":\"i1\",\"expectedVersion\":0,\"expectedState\":\"A\"}"
                .getBytes(StandardCharsets.UTF_8));
    assertFalse(MAPPER.readTree(tReply.payload()).get("transitioned").asBoolean());

    // Async error wrapper
    byte[] wrappedErr = FsmWireCodec.wrapAsyncError("c-err", dupCreate);
    JsonNode errNode = MAPPER.readTree(wrappedErr);
    assertFalse(errNode.get("ok").asBoolean());
    assertEquals("c-err", errNode.get("correlationId").asText());
  }

  @Test
  void blockingExecutorDrainsInFlightAndRejectsNewWork() throws Exception {
    try (FsmBlockingExecutor exec = new FsmBlockingExecutor(2)) {
      CountDownLatch started = new CountDownLatch(1);
      CountDownLatch release = new CountDownLatch(1);

      CompletableFuture<String> inFlight =
          exec.submit(
              () -> {
                started.countDown();
                try {
                  release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                  Thread.currentThread().interrupt();
                }
                return "done";
              });
      assertTrue(started.await(3, TimeUnit.SECONDS));

      CompletableFuture<Void> drain = exec.drainInFlight();
      assertTrue(exec.isDraining());
      assertFalse(drain.isDone());

      // New work rejected while draining
      CompletableFuture<String> rejected = exec.submit(() -> "nope");
      assertTrue(rejected.isCompletedExceptionally());

      release.countDown();
      assertEquals("done", inFlight.get(3, TimeUnit.SECONDS));
      drain.get(3, TimeUnit.SECONDS);
    }
  }

  @Test
  void componentHandlesBridgeTellWithTraceAndDeliverErrorPath() throws Exception {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    StateMachineEngine<S, Map<String, Object>> engine =
        StateMachineBuilder.<S, Map<String, Object>>create("m2", S.class)
            .state(S.A)
            .initial()
            .end()
            .state(S.B)
            .finalState()
            .end()
            .transition(S.A, S.B)
            .event("go")
            .always()
            .end()
            .build();
    registry.registerEnumMachine("m2", S.class, engine);
    engine.create("i1", Map.of());

    AtomicReference<Optional<TraceParent>> seenTrace = new AtomicReference<>();
    CompletableFuture<Void> tellReplySent = new CompletableFuture<>();
    SchemeParrotPort port =
        new SchemeParrotPort() {
          @Override
          public CompletionStage<SchemeMessage> ask(
              String p, SchemeMessage m, Duration t, Optional<TraceParent> tr) {
            return CompletableFuture.completedFuture(m);
          }

          @Override
          public CompletionStage<Void> tell(String p, SchemeMessage m, Optional<TraceParent> tr) {
            seenTrace.set(tr);
            tellReplySent.complete(null);
            return CompletableFuture.completedFuture(null);
          }

          @Override
          public CompletionStage<Void> deliver(
              String p, SchemeMessage m, Duration t, Optional<TraceParent> tr) {
            return tell(p, m, tr);
          }

          @Override
          public Flow.Publisher<ReceptionEvent> subscribe(String key) {
            return s -> {};
          }

          @Override
          public void close() {}
        };

    try (FsmBlockingExecutor exec = new FsmBlockingExecutor(2)) {
      FsmEngineComponent spi = new FsmEngineComponent(registry, exec);
      // Malformed config JSON must fail closed (never silently fall back to unrestricted!)
      assertThrows(
          IllegalArgumentException.class,
          () ->
              spi.behavior(
                  new ComponentContext(
                      "/user/fsm",
                      "1",
                      Option.apply("{bad".getBytes(StandardCharsets.UTF_8)),
                      Option.apply(port))));
      ComponentContext ctx =
          new ComponentContext("/user/fsm", "1", Option.empty(), Option.apply(port));
      ActorSystem<Object> sys = ActorSystem.create(spi.behavior(ctx), "fsm-tell-test");
      try {
        CausalTrace.Parent trace =
            new CausalTrace.Parent("0123456789abcdef0123456789abcdef", "0123456789abcdef");
        String tellPayload =
            ""
                + "{\"correlationId\":\"c-tell\",\"replyTo\":\"parrot://py-gw/user/c\","
                + "\"request\":{\"machineId\":\"m2\",\"instanceId\":\"i1\",\"eventId\":\"e1\",\"event\":\"go\"}}";
        sys.tell(
            new BridgeActor.BridgeTell(
                FsmWireCodec.TYPE_FIRE,
                tellPayload.getBytes(StandardCharsets.UTF_8),
                Option.apply(trace)));
        tellReplySent.get(3, TimeUnit.SECONDS);
        assertTrue(seenTrace.get().isPresent());
        assertEquals("0123456789abcdef0123456789abcdef", seenTrace.get().get().traceId());

        // Deliver error returns BridgeReplyErr
        Object deliverErr =
            AskPattern.ask(
                    sys,
                    (ActorRef<Object> replyTo) ->
                        new BridgeActor.BridgeDeliver(
                            FsmWireCodec.TYPE_GET,
                            "{\"machineId\":\"m2\",\"instanceId\":\"missing\"}"
                                .getBytes(StandardCharsets.UTF_8),
                            replyTo,
                            Option.empty()),
                    Duration.ofSeconds(3),
                    sys.scheduler())
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        assertInstanceOf(BridgeActor.BridgeReplyErr.class, deliverErr);
      } finally {
        sys.terminate();
      }
    }
  }

  @Test
  void wireDatumDualProtocolAndSexpComponentConfigWorkEndToEnd() throws Exception {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    StateMachineEngine<S, Map<String, Object>> engine =
        StateMachineBuilder.<S, Map<String, Object>>create("datum-m", S.class)
            .state(S.A)
            .initial()
            .end()
            .state(S.B)
            .finalState()
            .end()
            .transition(S.A, S.B)
            .event("go")
            .always()
            .end()
            .build();
    registry.registerEnumMachine("datum-m", S.class, engine);

    // S-Expr component config with comment
    String sexpCfg = ";; S-Expr whitelist config\n((allowedMachines . (\"datum-m\")))\n";
    try (FsmBlockingExecutor exec = new FsmBlockingExecutor(2)) {
      FsmEngineComponent spi = new FsmEngineComponent(registry, exec);
      ComponentContext ctx =
          new ComponentContext(
              "/user/fsm-datum",
              "1",
              Option.apply(sexpCfg.getBytes(StandardCharsets.UTF_8)),
              Option.empty());
      ActorSystem<Object> sys = ActorSystem.create(spi.behavior(ctx), "fsm-datum-protocol-test");
      try {
        // Create using +datum
        String createSexp =
            "((machineId . \"datum-m\") (instanceId . \"d-1\") (context . ((k . 42))))";
        Object rCreate =
            AskPattern.ask(
                    sys,
                    (ActorRef<Object> replyTo) ->
                        new BridgeActor.BridgeAsk(
                            FsmWireCodec.TYPE_CREATE + FsmWireCodec.DATUM_SUFFIX,
                            createSexp.getBytes(StandardCharsets.UTF_8),
                            replyTo),
                    Duration.ofSeconds(3),
                    sys.scheduler())
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        BridgeActor.BridgeReplyOk okCreate =
            assertInstanceOf(BridgeActor.BridgeReplyOk.class, rCreate);
        assertEquals(FsmWireCodec.TYPE_SNAPSHOT + FsmWireCodec.DATUM_SUFFIX, okCreate.typeKey());
        String snapDatum = new String(okCreate.payload(), StandardCharsets.UTF_8);
        assertTrue(snapDatum.contains("(state . \"A\")"));

        // Fire using +datum
        String fireSexp =
            "((machineId . \"datum-m\") (instanceId . \"d-1\") (eventId . \"e1\") (event . \"go\"))";
        Object rFire =
            AskPattern.ask(
                    sys,
                    (ActorRef<Object> replyTo) ->
                        new BridgeActor.BridgeAsk(
                            FsmWireCodec.TYPE_FIRE + FsmWireCodec.DATUM_SUFFIX,
                            fireSexp.getBytes(StandardCharsets.UTF_8),
                            replyTo),
                    Duration.ofSeconds(3),
                    sys.scheduler())
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        BridgeActor.BridgeReplyOk okFire = assertInstanceOf(BridgeActor.BridgeReplyOk.class, rFire);
        assertEquals(FsmWireCodec.TYPE_TRANSITION + FsmWireCodec.DATUM_SUFFIX, okFire.typeKey());
        assertTrue(
            new String(okFire.payload(), StandardCharsets.UTF_8).contains("(toState . \"B\")"));

        // Whitelist enforced from S-Expr config
        Object rForbidden =
            AskPattern.ask(
                    sys,
                    (ActorRef<Object> replyTo) ->
                        new BridgeActor.BridgeAsk(
                            FsmWireCodec.TYPE_GET + FsmWireCodec.DATUM_SUFFIX,
                            "((machineId . \"other\") (instanceId . \"x\"))"
                                .getBytes(StandardCharsets.UTF_8),
                            replyTo),
                    Duration.ofSeconds(3),
                    sys.scheduler())
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        assertEquals(
            FsmWireCodec.CODE_FORBIDDEN,
            assertInstanceOf(BridgeActor.BridgeReplyErr.class, rForbidden).code());
      } finally {
        sys.terminate();
      }
    }
  }
}
