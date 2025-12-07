package merak.fsm.examples.core;

import merak.fsm.spi.InstanceStatus;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证教程可执行，并覆盖规则拒绝、动作、恢复和超时分支。
 *
 * @author zshuo336@gmail.com
 */
class CoreExampleTest {
    @Test
    void runsRulesActionsAndResume() {
        var engine = CoreExample.newEngine();
        engine.create("steps_test", new HashMap<>());
        var started = engine.fire("steps_test", "start", Map.of());
        assertThat(started.getOutputs()).contains("Step started");
        assertThat(engine.getInstance("steps_test").getContext()).containsEntry("started", true);
        assertThat(engine.fire("steps_test", "finish", Map.of("stepCount", 1)).isTransitioned()).isFalse();
        engine.pause("steps_test");
        assertThat(engine.getInstance("steps_test").getStatus()).isEqualTo(InstanceStatus.PAUSED);
        assertThat(engine.restore("steps_test").isRunning()).isTrue();
        assertThat(engine.fire("steps_test", "finish", Map.of("stepCount", 2)).isCompleted()).isTrue();
        assertThat(engine.getInstance("steps_test").getCurrentState()).isEqualTo(CoreExample.Step.DONE);
    }

    @Test
    void routesTimeoutAndCancellation() {
        var engine = CoreExample.newEngine();
        engine.createFrom("steps_timeout", CoreExample.Step.RUNNING, new HashMap<>());
        // handleTimeout 是显式路由入口；测试无需等待时钟。
        assertThat(engine.handleTimeout("steps_timeout").getToState()).isEqualTo(CoreExample.Step.EXPIRED);
        engine.createFrom("steps_cancel", CoreExample.Step.RUNNING, new HashMap<>());
        assertThat(engine.fire("steps_cancel", "cancel", Map.of()).getToState()).isEqualTo(CoreExample.Step.CANCELLED);
    }
}
