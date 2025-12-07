package merak.fsm.condition;

import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.ConditionResult;
import merak.fsm.spi.ConditionType;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author zshuo336@gmail.com
 *
 * Rule-based Condition Evaluator - Evaluates complex expressions
 *
 * Supports expressions like:
 * - "stepCount != null && stepCount >= 2"
 * - "stepCount == null || stepCount < 2"
 * - "mode != 'PAUSED'"
 * - "mode == 'FAST'"
 *
 * @param <C> Context type
 */
@Slf4j
public class RuleConditionEvaluator<C> implements ConditionEvaluator<C> {

    // Pattern for single condition: field op value
    // e.g., "stepCount != null", "stepCount >= 2", "mode == 'FAST'"
    private static final Pattern CONDITION_PATTERN =
            Pattern.compile("([\\w.]+)\\s*(==|!=|>=|<=|>|<)\\s*([^&|]+)");

    @Override
    public ConditionResult evaluate(ConditionDefinition condition, C context) {
        String expression = condition.getExpression();

        if (expression == null || expression.isEmpty()) {
            return ConditionResult.satisfied();
        }

        try {
            boolean result = evaluateExpression(expression, context);
            log.debug("Rule evaluation: expression={}, result={}", expression, result);

            return result
                    ? ConditionResult.satisfied()
                    : ConditionResult.notSatisfied("Expression not satisfied: " + expression);

        } catch (Exception e) {
            log.error("Error evaluating rule: expression={}", expression, e);
            return ConditionResult.notSatisfied("Evaluation error: " + e.getMessage());
        }
    }

    @Override
    public ConditionType supportedType() {
        return ConditionType.RULE;
    }

    /**
     * Evaluate complex expression with && and || operators
     */
    private boolean evaluateExpression(String expression, C context) {
        expression = expression.trim();

        // Handle OR first (lower precedence)
        if (expression.contains("||")) {
            String[] parts = splitByOperator(expression, "||");
            for (String part : parts) {
                if (evaluateExpression(part.trim(), context)) {
                    return true; // Short-circuit OR
                }
            }
            return false;
        }

        // Handle AND (higher precedence)
        if (expression.contains("&&")) {
            String[] parts = splitByOperator(expression, "&&");
            for (String part : parts) {
                if (!evaluateExpression(part.trim(), context)) {
                    return false; // Short-circuit AND
                }
            }
            return true;
        }

        // Handle parentheses
        if (expression.startsWith("(") && expression.endsWith(")")) {
            return evaluateExpression(expression.substring(1, expression.length() - 1), context);
        }

        // Single condition
        return evaluateSingleCondition(expression, context);
    }

    /**
     * Split expression by operator, respecting parentheses
     */
    private String[] splitByOperator(String expression, String operator) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;

        for (int i = 0; i < expression.length(); i++) {
            char c = expression.charAt(i);
            if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (depth == 0 && expression.substring(i).startsWith(operator)) {
                parts.add(expression.substring(start, i));
                start = i + operator.length();
                i += operator.length() - 1;
            }
        }
        parts.add(expression.substring(start));

        return parts.toArray(new String[0]);
    }

    /**
     * Evaluate a single condition like "field op value"
     */
    private boolean evaluateSingleCondition(String expression, C context) {
        Matcher matcher = CONDITION_PATTERN.matcher(expression.trim());

        if (!matcher.matches()) {
            log.warn("Expression doesn't match pattern: {}", expression);
            return false;
        }

        String field = matcher.group(1).trim();
        String operator = matcher.group(2).trim();
        String expectedRaw = matcher.group(3).trim();

        // Parse expected value (handle null, numbers, strings)
        Object expected = parseValue(expectedRaw);

        // Get actual value from context
        Object actual = getFieldValue(field, context);

        log.debug("Evaluating: {}={} {} {}", field, actual, operator, expected);

        return compare(actual, operator, expected);
    }

    /**
     * Parse value from expression (null, number, or string)
     */
    private Object parseValue(String value) {
        value = value.trim();

        // null literal
        if ("null".equalsIgnoreCase(value)) {
            return null;
        }

        // Remove quotes for string literals
        if ((value.startsWith("'") && value.endsWith("'")) ||
            (value.startsWith("\"") && value.endsWith("\""))) {
            return value.substring(1, value.length() - 1);
        }

        // Try to parse as number
        try {
            if (value.contains(".")) {
                return Double.parseDouble(value);
            }
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            // Return as string
            return value;
        }
    }

    /**
     * Compare actual value with expected value using operator
     */
    private boolean compare(Object actual, String operator, Object expected) {
        // Handle null comparisons
        if (expected == null) {
            switch (operator) {
                case "==": return actual == null;
                case "!=": return actual != null;
                default: return false; // >, <, >=, <= don't make sense with null
            }
        }

        if (actual == null) {
            switch (operator) {
                case "==": return false;
                case "!=": return true;
                default: return false;
            }
        }

        // String comparison
        String actualStr = String.valueOf(actual);
        String expectedStr = String.valueOf(expected);

        switch (operator) {
            case "==":
                return actualStr.equals(expectedStr);
            case "!=":
                return !actualStr.equals(expectedStr);
            case ">":
                return compareNumeric(actual, expected) > 0;
            case "<":
                return compareNumeric(actual, expected) < 0;
            case ">=":
                return compareNumeric(actual, expected) >= 0;
            case "<=":
                return compareNumeric(actual, expected) <= 0;
            default:
                return false;
        }
    }

    /**
     * Numeric comparison
     */
    private int compareNumeric(Object a, Object b) {
        try {
            double numA = toDouble(a);
            double numB = toDouble(b);
            return Double.compare(numA, numB);
        } catch (NumberFormatException e) {
            return String.valueOf(a).compareTo(String.valueOf(b));
        }
    }

    private double toDouble(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        return Double.parseDouble(String.valueOf(value));
    }

    @SuppressWarnings("unchecked")
    private Object getFieldValue(String field, C context) {
        if (context == null) {
            return null;
        }

        // Support dot notation for nested fields
        String[] parts = field.split("\\.");
        Object current = context;

        for (String part : parts) {
            if (current == null) {
                return null;
            }

            if (current instanceof Map) {
                current = ((Map<String, Object>) current).get(part);
            } else {
                // Try reflection for non-map objects
                try {
                    var fieldObj = current.getClass().getDeclaredField(part);
                    fieldObj.setAccessible(true);
                    current = fieldObj.get(current);
                } catch (Exception e) {
                    log.debug("Cannot access field {} on {}", part, current.getClass());
                    return null;
                }
            }
        }

        return current;
    }
}
