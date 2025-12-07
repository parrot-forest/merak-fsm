package merak.fsm.examples.core;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import merak.fsm.action.ActionResult;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.spi.ActionHandler;
import merak.fsm.spi.ActionType;

/**
 * 通过通用步骤演示构建器、事件、规则、动作、超时和暂停恢复。
 *
 * @author zshuo336@gmail.com
 */
public final class CoreExample {
  private CoreExample() {}

  public enum Step {
    READY,
    RUNNING,
    DONE,
    EXPIRED,
    CANCELLED
  }

  public static StateMachineEngine<Step, Map<String, Object>> newEngine() {
    return newEngine(java.time.Clock.systemUTC());
  }

  public static StateMachineEngine<Step, Map<String, Object>> newEngine(java.time.Clock clock) {
    return StateMachineBuilder.<Step, Map<String, Object>>create("steps", Step.class)
        .clock(clock)
        .state(Step.READY)
        .initial()
        .end()
        .state(Step.RUNNING)
        .onEntry(ActionDefinition.fixed("recordStart"))
        .timeout(Duration.ofSeconds(30), Step.EXPIRED)
        .end()
        .state(Step.DONE)
        .finalState()
        .end()
        .state(Step.EXPIRED)
        .finalState()
        .end()
        .state(Step.CANCELLED)
        .finalState()
        .end()
        .transition(Step.READY, Step.RUNNING)
        .event("start")
        .always()
        .end()
        .transition(Step.RUNNING, Step.DONE)
        .event("finish")
        .when("stepCount >= 2")
        .end()
        .transition(Step.RUNNING, Step.CANCELLED)
        .event("cancel")
        .always()
        .end()
        .actionHandler(new RecordingHandler())
        .build();
  }

  public static void main(String[] args) {
    var engine = newEngine();
    // Map 上下文必须可变；输入和动作结果都会合并到此 Map 中。
    engine.create("steps_demo", new HashMap<>());
    engine.fire("steps_demo", "start", Map.of());
    var waiting = engine.fire("steps_demo", "finish", Map.of("stepCount", 1));
    if (waiting.isTransitioned()) {
      throw new IllegalStateException("The rule should keep the instance running");
    }
    engine.pause("steps_demo");
    engine.restore("steps_demo");
    var done = engine.fire("steps_demo", "finish", Map.of("stepCount", 2));
    if (!done.isCompleted()) {
      throw new IllegalStateException("The example should complete");
    }
    System.getLogger(CoreExample.class.getName())
        .log(
            System.Logger.Level.INFO,
            "Core example: {0}",
            engine.getInstance("steps_demo").getCurrentState());
  }

  /**
   * ref 只是标识；具体如何执行由 ActionHandler 自行定义。
   *
   * @author zshuo336@gmail.com
   */
  public static final class RecordingHandler implements ActionHandler<Map<String, Object>> {
    @Override
    public ActionType supportedType() {
      return ActionType.FIXED;
    }

    @Override
    public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
      if (!"recordStart".equals(action.getHandlerRef())) {
        return ActionResult.fail("Unknown action: " + action.getHandlerRef());
      }
      return ActionResult.builder()
          .success(true)
          .outputs(List.of("Step started"))
          .contextUpdates(Map.of("started", true))
          .build();
    }
  }
}
