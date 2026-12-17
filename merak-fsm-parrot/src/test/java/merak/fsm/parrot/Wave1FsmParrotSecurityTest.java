package merak.fsm.parrot;

import static org.junit.jupiter.api.Assertions.*;

import akka.actor.typed.ActorRef;
import akka.actor.typed.ActorSystem;
import akka.actor.typed.javadsl.AskPattern;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.scheme.FsmEngineRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import parrot.protocol.jvm.BridgeActor;
import parrot.protocol.jvm.ComponentContext;
import scala.Option;

@Timeout(30)
class Wave1FsmParrotSecurityTest {
  enum S {
    A,
    B
  }

  @Test
  void fsmComponentFailsClosedOnMalformedAndExplicitEmptyAllowedMachines() throws Exception {
    FsmEngineRegistry registry = new FsmEngineRegistry();
    var engine =
        StateMachineBuilder.<S, Map<String, Object>>create("secret-fsm", S.class)
            .state(S.A)
            .initial()
            .end()
            .state(S.B)
            .finalState()
            .end()
            .transition(S.A, S.B)
            .id("t1")
            .event("go")
            .always()
            .end()
            .build();
    registry.registerEnumMachine("secret-fsm", S.class, engine);

    FsmEngineComponent component = new FsmEngineComponent(registry, FsmBlockingExecutor.shared());

    // Malformed config must throw immediately (fail-closed)
    assertThrows(
        IllegalArgumentException.class,
        () ->
            component.behavior(
                new ComponentContext(
                    "/user/fsm",
                    "1",
                    Option.apply("{broken-json".getBytes(StandardCharsets.UTF_8)),
                    Option.empty())));

    // Explicit empty allowedMachines -> deny all (403)
    byte[] denyAll = "{\"allowedMachines\": []}".getBytes(StandardCharsets.UTF_8);
    ActorSystem<Object> sys =
        ActorSystem.create(
            component.behavior(
                new ComponentContext("/user/fsm", "1", Option.apply(denyAll), Option.empty())),
            "fsm-denyall-test");
    try {
      Object reply =
          AskPattern.ask(
                  sys,
                  (ActorRef<Object> replyTo) ->
                      new BridgeActor.BridgeAsk(
                          FsmWireCodec.TYPE_CREATE,
                          "{\"machineId\":\"secret-fsm\",\"instanceId\":\"i1\"}"
                              .getBytes(StandardCharsets.UTF_8),
                          replyTo,
                          Option.empty()),
                  Duration.ofSeconds(5),
                  sys.scheduler())
              .toCompletableFuture()
              .get(5, TimeUnit.SECONDS);
      BridgeActor.BridgeReplyErr err = assertInstanceOf(BridgeActor.BridgeReplyErr.class, reply);
      assertEquals(FsmWireCodec.CODE_FORBIDDEN, err.code());
    } finally {
      sys.terminate();
    }
  }
}
