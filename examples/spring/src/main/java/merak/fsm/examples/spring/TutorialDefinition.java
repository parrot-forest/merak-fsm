package merak.fsm.examples.spring;

import merak.fsm.definition.StateType;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionType;
import merak.fsm.spring.annotation.*;
import org.springframework.stereotype.Component;

/**
 * 声明状态、生命周期动作、优先级、规则、自动转换和超时目标。
 * 方法作为注解载体；执行逻辑由 TutorialActions 提供。
 *
 * @author zshuo336@gmail.com
 */
@Component
@FSMDefinition(machineId = "tutorial", name = "Step tutorial", stateEnum = TutorialState.class)
public class TutorialDefinition {
    @FSMState(value = "READY", type = StateType.INITIAL)
    @OnEntry(@Action(type = ActionType.FIXED, ref = "recordReady"))
    void ready() {}

    @FSMState(value = "WAITING", timeoutMs = 30000, timeoutTarget = "EXPIRED")
    @During(@Action(type = ActionType.FIXED, ref = "recordInput"))
    @OnExit(@Action(type = ActionType.FIXED, ref = "recordExit"))
    void waiting() {}

    @FSMState("PROCESSING")
    @OnEntry(@Action(type = ActionType.FIXED, ref = "process"))
    void processing() {}

    @FSMState(value = "DONE", type = StateType.FINAL)
    @OnEntry(@Action(type = ActionType.FIXED, ref = "recordDone"))
    void done() {}

    @FSMState(value = "EXPIRED", type = StateType.FINAL)
    void expired() {}

    @FSMState(value = "CANCELLED", type = StateType.FINAL)
    void cancelled() {}

    @FSMTransition(from = "READY", to = "WAITING", event = "start")
    @OnTransition(@Action(type = ActionType.FIXED, ref = "recordStart"))
    void start() {}

    // evaluate 先执行 @During；随后此规则读取动作更新过的上下文。
    @FSMTransition(from = "WAITING", to = "PROCESSING", priority = 10,
            condition = @Condition(type = ConditionType.RULE, expr = "stepCount >= 2"))
    void enoughSteps() {}

    @FSMTransition(from = "PROCESSING", to = "DONE",
            condition = @Condition(type = ConditionType.AUTO))
    void finishAutomatically() {}

    // fire 只检查对应事件；优先级用于同一路由入口内的候选排序。
    @FSMTransition(from = "WAITING", to = "CANCELLED", event = "cancel", priority = 100)
    void cancel() {}
}
