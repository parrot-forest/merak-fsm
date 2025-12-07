package merak.fsm.condition;

import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.ConditionResult;
import merak.fsm.spi.ConditionType;

/**
 * @author zshuo336@gmail.com
 *
 * Always True Condition Evaluator - Always returns satisfied
 *
 * @param <C> Context type
 */
public class AlwaysTrueEvaluator<C> implements ConditionEvaluator<C> {

    @Override
    public ConditionResult evaluate(ConditionDefinition condition, C context) {
        return ConditionResult.satisfied();
    }

    @Override
    public ConditionType supportedType() {
        return ConditionType.ALWAYS;
    }
}
