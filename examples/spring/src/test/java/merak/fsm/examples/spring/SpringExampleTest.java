package merak.fsm.examples.spring;

import merak.fsm.core.StateMachineEngine;
import merak.fsm.core.StateMachineRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 通过真实自动配置验证教程中的扫描、动作、自动转换和分支。
 *
 * @author zshuo336@gmail.com
 */
@SpringBootTest(classes = SpringExample.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
class SpringExampleTest {
    @Autowired
    private StateMachineRegistry registry;

    @Test
    void scansDefinitionAndRunsLifecycle() {
        StateMachineEngine<TutorialState, Map<String, Object>> engine = registry.getEngine("tutorial");
        assertThat(engine).isNotNull();
        engine.create("tutorial_test", new HashMap<>());
        engine.fire("tutorial_test", "start", Map.of());
        assertThat(engine.evaluate("tutorial_test", Map.of()).isTransitioned()).isFalse();
        assertThat(engine.getInstance("tutorial_test").getContext()).containsEntry("stepCount", 1);
        var result = engine.evaluate("tutorial_test", Map.of());
        assertThat(result.isCompleted()).isTrue();
        assertThat(engine.getInstance("tutorial_test").getCurrentState()).isEqualTo(TutorialState.DONE);
        assertThat(engine.getInstance("tutorial_test").getContext()).containsEntry("processed", true);
        assertThat(result.getOutputs()).contains("Done");
    }

    @Test
    void routesTimeoutAndPrioritizesCancel() {
        StateMachineEngine<TutorialState, Map<String, Object>> engine = registry.getEngine("tutorial");
        engine.createFrom("tutorial_timeout", TutorialState.WAITING, new HashMap<>());
        assertThat(engine.handleTimeout("tutorial_timeout").getToState()).isEqualTo(TutorialState.EXPIRED);
        engine.createFrom("tutorial_cancel", TutorialState.WAITING, new HashMap<>(Map.of("stepCount", 2)));
        assertThat(engine.fire("tutorial_cancel", "cancel", Map.of()).getToState()).isEqualTo(TutorialState.CANCELLED);
    }
}
