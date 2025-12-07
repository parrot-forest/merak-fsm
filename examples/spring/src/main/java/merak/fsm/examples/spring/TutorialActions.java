package merak.fsm.examples.spring;

import merak.fsm.action.ActionResult;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.spi.ActionHandler;
import merak.fsm.spi.ActionType;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 通过显式分发表实现 FIXED 动作，不需要外部服务或反射调用。
 *
 * @author zshuo336@gmail.com
 */
@Component
public class TutorialActions implements ActionHandler<Map<String, Object>> {
    @Override
    public ActionType supportedType() { return ActionType.FIXED; }

    @Override
    public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
        return switch (action.getHandlerRef()) {
            case "recordReady" -> ActionResult.success(List.of("Ready"));
            case "recordStart" -> ActionResult.success(List.of("Started"));
            case "recordInput" -> ActionResult.successWithUpdates(Map.of("stepCount",
                    ((Number) context.getOrDefault("stepCount", 0)).intValue() + 1));
            case "recordExit" -> ActionResult.success(List.of("Leaving waiting state"));
            case "process" -> ActionResult.successWithUpdates(Map.of("processed", true));
            case "recordDone" -> ActionResult.success(List.of("Done"));
            default -> ActionResult.fail("Unknown action: " + action.getHandlerRef());
        };
    }
}
