package merak.fsm;

import static org.junit.jupiter.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import merak.fsm.action.ActionResult;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.core.*;
import merak.fsm.definition.*;
import merak.fsm.exception.FSMException;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.spi.*;
import org.junit.jupiter.api.Test;

/**
 * Wave 4 verification for merak-fsm-core: shared compiler, JSON parity, >32 String states, engine &
 * rule fixes.
 */
class Wave4CoreSharedCompilerTest {

  record ScoreRecord(int score, boolean vip) {}

  static final class OrderPojo {
    private final int amount;
    private final boolean active;

    OrderPojo(int amount, boolean active) {
      this.amount = amount;
      this.active = active;
    }

    public int getAmount() {
      return amount;
    }

    public boolean isActive() {
      return active;
    }
  }

  @Test
  void jsonCodecCompilesAllStateAndTransitionFieldsAndSupportsUnboundedStringStates() {
    String json =
        """
        {
          "id": "order-json-full",
          "name": "Full Order Machine",
          "description": "Covers entry/exit/during, timeout, completionDelay, priority, multi-actions",
          "states": {
            "CREATED": {
              "type": "initial",
              "description": "Initial order state",
              "entryActions": [{"type": "fixed", "handlerRef": "rec", "params": {"tag": "enter-created"}}],
              "exitActions": [{"type": "fixed", "handlerRef": "rec", "params": {"tag": "exit-created"}}],
              "duringActions": [{"type": "fixed", "handlerRef": "rec", "params": {"tag": "during-created"}}],
              "timeoutMs": 5000,
              "timeoutTarget": "EXPIRED"
            },
            "PAID": {"type": "normal"},
            "EXPIRED": {"type": "final", "completionDelayMs": 250},
            "DONE": {"type": "final", "completionDelayMs": 100}
          },
          "transitions": [
            {
              "id": "low-prio",
              "from": "CREATED",
              "to": "EXPIRED",
              "event": "PAY",
              "priority": 1,
              "condition": {"type": "rule", "expression": "amount > 0"}
            },
            {
              "id": "high-prio",
              "from": "CREATED",
              "to": "PAID",
              "event": "PAY",
              "priority": 10,
              "description": "Preferred payment transition",
              "condition": {"type": "rule", "expression": "amount >= 100"},
              "actions": [
                {"type": "fixed", "handlerRef": "rec", "params": {"tag": "pay-1"}},
                {"type": "fixed", "handlerRef": "rec", "params": {"tag": "pay-2"}}
              ]
            },
            {
              "id": "auto-finish",
              "from": "PAID",
              "to": "DONE",
              "condition": "auto"
            }
          ]
        }
        """;

    StateMachineDefinition<String> def = JsonStateMachineCodec.parseStringStates(json);
    assertEquals("order-json-full", def.getMachineId());
    assertEquals("Full Order Machine", def.getName());
    assertEquals(Duration.ofMillis(5000), def.getStateDefinition("CREATED").getTimeout());
    assertEquals("EXPIRED", def.getStateDefinition("CREATED").getTimeoutTarget());
    assertEquals(Duration.ofMillis(100), def.getStateDefinition("DONE").getCompletionDelay());

    List<String> trace = new ArrayList<>();
    ActionHandler<Map<String, Object>> recorder =
        new ActionHandler<>() {
          @Override
          public ActionType supportedType() {
            return ActionType.FIXED;
          }

          @Override
          public String getHandlerId() {
            return "rec";
          }

          @Override
          public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
            trace.add(String.valueOf(action.getParams().get("tag")));
            return ActionResult.success();
          }
        };

    StateMachineEngine<String, Map<String, Object>> engine =
        StateMachineBuilder.<String, Map<String, Object>>fromDefinition(def)
            .actionHandler(recorder)
            .build();
    engine.create("i-1", new HashMap<>(Map.of("amount", 150)));
    var res = engine.fire("i-1", "PAY", Map.of());
    assertTrue(res.isTransitioned());
    assertEquals("DONE", res.getToState());
    assertTrue(res.isCompleted());
    assertEquals(List.of("enter-created", "exit-created", "pay-1", "pay-2"), trace);

    // Unbounded String states (> 32 states) compile & run cleanly!
    Map<String, Object> manyStates = new LinkedHashMap<>();
    for (int i = 0; i < 40; i++) {
      manyStates.put("S" + i, i == 0 ? "initial" : (i == 39 ? "final" : "normal"));
    }
    Map<String, Object> bigDoc = new LinkedHashMap<>();
    bigDoc.put("id", "big-40-states");
    bigDoc.put("states", manyStates);
    bigDoc.put(
        "transitions",
        List.of(Map.of("from", "S0", "to", "S39", "event", "JUMP", "condition", "always")));
    StateMachineDefinition<String> bigDef =
        StateMachineDocumentCompiler.compileStringStates(
            bigDoc, StateMachineDocumentCompiler.CompileOptions.coreOnly());
    assertEquals(40, bigDef.getStates().size());

    // Unknown state/condition/action types MUST fail fast!
    assertThrows(
        IllegalArgumentException.class,
        () ->
            JsonStateMachineCodec.parseStringStates(
                "{\"id\":\"bad\",\"states\":{\"A\":\"bogus\"},\"transitions\":[]}"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            JsonStateMachineCodec.parseStringStates(
                "{\"id\":\"bad\",\"states\":{\"A\":\"initial\",\"B\":\"final\"},\"transitions\":[{\"from\":\"A\",\"to\":\"B\",\"condition\":{\"type\":\"mystery\"}}]}"));
  }

  @Test
  void pauseRestoreShiftsDeadlineJumpToRejectsPausedScopedExecutingAndDeleteWork() {
    AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
    Clock mutableClock =
        new Clock() {
          @Override
          public ZoneId getZone() {
            return ZoneOffset.UTC;
          }

          @Override
          public Clock withZone(ZoneId zone) {
            return this;
          }

          @Override
          public Instant instant() {
            return now.get();
          }
        };

    // Engine B driven inside Engine A's action (proves EXECUTING is scoped per (engine,
    // instanceId))
    StateMachineEngine<String, Map<String, Object>> engineB =
        StateMachineBuilder.<String, Map<String, Object>>create("fsm-b", String.class)
            .clock(mutableClock)
            .state("B0")
            .initial()
            .end()
            .state("B1")
            .finalState()
            .end()
            .transition("B0", "B1")
            .id("b-go")
            .event("GO")
            .always()
            .end()
            .build();
    engineB.create("b-inst", new HashMap<>());

    StateMachineEngine<String, Map<String, Object>> engineA =
        StateMachineBuilder.<String, Map<String, Object>>create("fsm-a", String.class)
            .clock(mutableClock)
            .actionHandler(
                new ActionHandler<>() {
                  @Override
                  public ActionType supportedType() {
                    return ActionType.FIXED;
                  }

                  @Override
                  public String getHandlerId() {
                    return "driveB";
                  }

                  @Override
                  public ActionResult execute(
                      ActionDefinition action, Map<String, Object> context) {
                    var bRes = engineB.fire("b-inst", "GO", Map.of());
                    return bRes.isTransitioned()
                        ? ActionResult.success()
                        : ActionResult.fail("B failed");
                  }
                })
            .state("WAIT")
            .initial()
            .timeout(Duration.ofSeconds(10), "EXPIRED")
            .end()
            .state("EXPIRED")
            .finalState()
            .end()
            .state("DONE")
            .finalState()
            .end()
            .transition("WAIT", "DONE")
            .id("finish")
            .event("COMPLETE")
            .always()
            .action(ActionDefinition.fixed("driveB"))
            .end()
            .persistence(new InMemoryPersistence<>())
            .build();

    engineA.create("a-1", new HashMap<>());
    // Pause at t=3s (7s remaining), resume at t=15s -> deadline MUST shift from t=10s to t=22s!
    now.set(Instant.parse("2026-01-01T00:00:03Z"));
    engineA.pause("a-1");
    assertThrows(FSMException.class, () -> engineA.jumpTo("a-1", "DONE", "illegal while paused"));

    now.set(Instant.parse("2026-01-01T00:00:15Z"));
    var restored = engineA.restore("a-1");
    assertEquals(Instant.parse("2026-01-01T00:00:22Z"), restored.getDeadline());

    // At t=18s timeout must NOT fire yet (deadline shifted to t=22s)
    now.set(Instant.parse("2026-01-01T00:00:18Z"));
    assertFalse(engineA.handleTimeout("a-1").isTransitioned());

    // Completing Engine A triggers Engine B synchronously from inside Engine A's action!
    var doneRes = engineA.fire("a-1", "COMPLETE", Map.of());
    assertTrue(doneRes.isTransitioned());
    assertEquals("B1", engineB.getInstance("b-inst").getCurrentState());

    // Delete removes instance cleanly
    assertTrue(engineA.delete("a-1"));
    assertNull(engineA.getInstance("a-1"));
    assertFalse(engineA.delete("a-1"));
  }

  @Test
  void ruleConditionEvaluatorSupportsPojoGettersAndJavaRecords() {
    var pojoEval = new RuleConditionEvaluator<OrderPojo>();
    assertTrue(
        pojoEval
            .evaluate(
                ConditionDefinition.rule("amount >= 100 && active == true"),
                new OrderPojo(150, true))
            .isSatisfied());
    assertFalse(
        pojoEval
            .evaluate(
                ConditionDefinition.rule("amount >= 100 && active == true"),
                new OrderPojo(150, false))
            .isSatisfied());

    var recEval = new RuleConditionEvaluator<ScoreRecord>();
    assertTrue(
        recEval
            .evaluate(
                ConditionDefinition.rule("score > 80 && vip == 'true'"), new ScoreRecord(95, true))
            .isSatisfied());
  }
}
