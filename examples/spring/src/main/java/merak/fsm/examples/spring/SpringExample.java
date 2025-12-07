package merak.fsm.examples.spring;

import merak.fsm.core.StateMachineEngine;
import merak.fsm.core.StateMachineRegistry;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.HashMap;
import java.util.Map;

/**
 * 启动无 Web 服务的 Spring Boot 教程，完成后释放容器。
 *
 * @author zshuo336@gmail.com
 */
@SpringBootApplication
public class SpringExample {
    public static void main(String[] args) {
        var app = new SpringApplication(SpringExample.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        try (var context = app.run(args)) {
            StateMachineEngine<TutorialState, Map<String, Object>> engine = context
                    .getBean(StateMachineRegistry.class).getEngine("tutorial");
            engine.create("tutorial_demo", new HashMap<>());
            engine.fire("tutorial_demo", "start", Map.of());
            engine.evaluate("tutorial_demo", Map.of());
            var done = engine.evaluate("tutorial_demo", Map.of());
            if (!done.isCompleted()) {
                throw new IllegalStateException("The tutorial should complete");
            }
            System.getLogger(SpringExample.class.getName()).log(System.Logger.Level.INFO,
                    "Spring example: {0}", engine.getInstance("tutorial_demo").getCurrentState());
        }
    }
}
