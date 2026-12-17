package merak.fsm.parrot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import akka.actor.typed.ActorRef;
import akka.actor.typed.ActorSystem;
import akka.actor.typed.javadsl.AskPattern;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.scheme.FsmEngineRegistry;
import merak.fsm.scheme.MerakFsmSchemeLibrary;
import merak.fsm.scheme.SchemeFsmRuntime;
import merak.fsm.scheme.SchemeScriptRegistry;
import org.junit.jupiter.api.Test;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.ResourceLimits;
import parrot.lang.scheme.akka.ReceptionEvent;
import parrot.lang.scheme.akka.SchemeMessage;
import parrot.lang.scheme.akka.SchemeParrotPort;
import parrot.lang.scheme.akka.TraceParent;
import parrot.protocol.jvm.BridgeActor;
import parrot.protocol.jvm.ComponentContext;
import scala.Option;

class FsmEngineComponentTest {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  enum Step {
    INIT,
    PAID,
    DONE
  }

  @Test
  void bridgeAskDeliverDrainAndModeABSharedRegistryConsistency() throws Exception {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    StateMachineEngine<Step, Map<String, Object>> engine =
        StateMachineBuilder.<Step, Map<String, Object>>create("orders", Step.class)
            .state(Step.INIT)
            .initial()
            .end()
            .state(Step.PAID)
            .end()
            .state(Step.DONE)
            .finalState()
            .end()
            .transition(Step.INIT, Step.PAID)
            .event("pay")
            .always()
            .end()
            .transition(Step.PAID, Step.DONE)
            .event("ship")
            .always()
            .end()
            .build();
    registry.registerEnumMachine("orders", Step.class, engine);

    AtomicReference<String> asyncReplyPath = new AtomicReference<>();
    AtomicReference<SchemeMessage> asyncReplyMsg = new AtomicReference<>();
    CompletableFuture<Void> asyncSent = new CompletableFuture<>();
    SchemeParrotPort fakeOutbound =
        new SchemeParrotPort() {
          @Override
          public CompletionStage<SchemeMessage> ask(
              String path, SchemeMessage message, Duration timeout, Optional<TraceParent> trace) {
            return CompletableFuture.completedFuture(message);
          }

          @Override
          public CompletionStage<Void> tell(
              String path, SchemeMessage message, Optional<TraceParent> trace) {
            asyncReplyPath.set(path);
            asyncReplyMsg.set(message);
            asyncSent.complete(null);
            return CompletableFuture.completedFuture(null);
          }

          @Override
          public CompletionStage<Void> deliver(
              String path, SchemeMessage message, Duration timeout, Optional<TraceParent> trace) {
            return tell(path, message, trace);
          }

          @Override
          public Flow.Publisher<ReceptionEvent> subscribe(String key) {
            return subscriber -> {};
          }

          @Override
          public void close() {}
        };

    try (FsmBlockingExecutor exec = new FsmBlockingExecutor(4)) {
      FsmEngineComponent spi = new FsmEngineComponent(registry, exec);
      byte[] cfg = "{\"allowedMachines\":[\"orders\"]}".getBytes(StandardCharsets.UTF_8);
      ComponentContext ctx =
          new ComponentContext(
              "/user/fsm-engine", "1.0.0", Option.apply(cfg), Option.apply(fakeOutbound));

      ActorSystem<Object> system = ActorSystem.create(spi.behavior(ctx), "fsm-component-test");
      try {
        // 1. Mode A (Parrot Wire BridgeAsk): Create instance
        Object createReply =
            AskPattern.ask(
                    system,
                    (ActorRef<Object> replyTo) ->
                        new BridgeActor.BridgeAsk(
                            FsmWireCodec.TYPE_CREATE,
                            "{\"machineId\":\"orders\",\"instanceId\":\"o-1\",\"context\":{\"amount\":50}}"
                                .getBytes(StandardCharsets.UTF_8),
                            replyTo),
                    Duration.ofSeconds(3),
                    system.scheduler())
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        BridgeActor.BridgeReplyOk okCreate =
            assertInstanceOf(BridgeActor.BridgeReplyOk.class, createReply);
        assertEquals(FsmWireCodec.TYPE_SNAPSHOT, okCreate.typeKey());
        assertEquals("INIT", MAPPER.readTree(okCreate.payload()).get("state").asText());

        // 2. Mode B (Scheme library) transitions the SAME instance o-1 from INIT -> PAID
        try (SchemeFsmRuntime schemeRt = new SchemeFsmRuntime()) {
          NativeLibrary fsmLib =
              MerakFsmSchemeLibrary.create(registry, new SchemeScriptRegistry(), schemeRt);
          try (Engine scheme =
              new Engine(text -> {}, Map.of(), List.of(fsmLib), ResourceLimits.DEFAULT)) {
            Engine.Result res =
                scheme.evaluate(
                    "mode-b.ss",
                    "(import (rnrs) (merak fsm))\n"
                        + "(define m (fsm-lookup \"orders\"))\n"
                        + "(cdr (assoc 'to-state (fsm-fire m \"o-1\" \"evt-pay\" \"pay\" '())))\n");
            assertEquals("\"PAID\"", Engine.write(res.value));
          }
        }

        // 3. Mode A (Parrot Wire BridgeDeliver + async replyTo correlation for Erlang/Python): PAID
        // -> DONE
        String asyncDeliverBody =
            ""
                + "{\"correlationId\":\"c-91ab\","
                + "\"replyTo\":\"parrot://erl-gw-1/user/session-mgr\","
                + "\"request\":{\"machineId\":\"orders\",\"instanceId\":\"o-1\",\"eventId\":\"evt-ship\",\"event\":\"ship\"}}";
        Object deliverReply =
            AskPattern.ask(
                    system,
                    (ActorRef<Object> replyTo) ->
                        new BridgeActor.BridgeDeliver(
                            FsmWireCodec.TYPE_FIRE,
                            asyncDeliverBody.getBytes(StandardCharsets.UTF_8),
                            replyTo,
                            Option.empty()),
                    Duration.ofSeconds(3),
                    system.scheduler())
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        assertEquals(BridgeActor.BridgeCompleted$.MODULE$, deliverReply);
        asyncSent.get(3, TimeUnit.SECONDS);
        assertEquals("parrot://erl-gw-1/user/session-mgr", asyncReplyPath.get());
        assertEquals(FsmWireCodec.TYPE_REPLY, asyncReplyMsg.get().typeKey());
        JsonNode wrapped = MAPPER.readTree(asyncReplyMsg.get().payload());
        assertEquals("c-91ab", wrapped.get("correlationId").asText());
        assertTrue(wrapped.get("ok").asBoolean());
        assertEquals("DONE", wrapped.get("body").get("toState").asText());

        // 4. Whitelist rejection returns structured merak.forbidden error
        Object forbiddenReply =
            AskPattern.ask(
                    system,
                    (ActorRef<Object> replyTo) ->
                        new BridgeActor.BridgeAsk(
                            FsmWireCodec.TYPE_GET,
                            "{\"machineId\":\"secret-machine\",\"instanceId\":\"x\"}"
                                .getBytes(StandardCharsets.UTF_8),
                            replyTo),
                    Duration.ofSeconds(3),
                    system.scheduler())
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        BridgeActor.BridgeReplyErr err =
            assertInstanceOf(BridgeActor.BridgeReplyErr.class, forbiddenReply);
        assertEquals(FsmWireCodec.CODE_FORBIDDEN, err.code());
        JsonNode errJson = MAPPER.readTree(err.detail());
        assertEquals("merak.forbidden", errJson.get("error").asText());
        assertFalse(errJson.get("retryable").asBoolean());

        // 5. Graceful drain completes cleanly
        spi.parrotDrain().get(3, TimeUnit.SECONDS);
      } finally {
        system.terminate();
      }
    }
  }
}
