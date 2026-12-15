package merak.fsm.condition;

import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.util.*;
import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.ConditionResult;
import merak.fsm.spi.ConditionType;

/**
 * Bounded comparison language: paths, literals, comparisons, parentheses, && and ||. No method
 * calls, scripts or private-field access. Numeric comparisons use BigDecimal.
 *
 * @author zshuo336@gmail.com
 */
public class RuleConditionEvaluator<C> implements ConditionEvaluator<C> {
  private static final Map<String, Node> CACHE =
      new LinkedHashMap<>(64, .75f, true) {
        protected boolean removeEldestEntry(Map.Entry<String, Node> eldest) {
          return size() > 512;
        }
      };

  private interface Node {
    boolean test(Object context);
  }

  public ConditionType supportedType() {
    return ConditionType.RULE;
  }

  public ConditionResult evaluate(ConditionDefinition condition, C context) {
    try {
      if (condition == null) throw new IllegalArgumentException("Rule condition is required");
      return compile(condition.getExpression()).test(context)
          ? ConditionResult.satisfied()
          : ConditionResult.notSatisfied("Rule did not match");
    } catch (RuntimeException ex) {
      return ConditionResult.notSatisfied("Invalid rule or value: " + ex.getMessage());
    }
  }

  public static void validate(String expression) {
    compile(expression);
  }

  private static Node compile(String expression) {
    if (expression == null || expression.isBlank())
      throw new IllegalArgumentException("Rule must not be blank");
    if (expression.length() > 4096)
      throw new IllegalArgumentException("Rule exceeds 4096 characters");
    synchronized (CACHE) {
      Node node = CACHE.get(expression);
      if (node == null) {
        node = new Parser(expression).parse();
        CACHE.put(expression, node);
      }
      return node;
    }
  }

  private record Token(String text, boolean quoted) {}

  private static final class Parser {
    final List<Token> tokens = new ArrayList<>();
    int position;

    Parser(String expression) {
      for (int i = 0; i < expression.length(); ) {
        char ch = expression.charAt(i);
        if (Character.isWhitespace(ch)) {
          i++;
          continue;
        }
        if (ch == '\'' || ch == '"') {
          char quote = ch;
          StringBuilder value = new StringBuilder();
          boolean closed = false;
          i++;
          while (i < expression.length()) {
            ch = expression.charAt(i++);
            if (ch == quote) {
              closed = true;
              break;
            }
            if (ch == '\\') {
              if (i == expression.length()) throw error("Unterminated escape");
              char escape = expression.charAt(i++);
              value.append(
                  switch (escape) {
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    case 't' -> '\t';
                    default -> escape;
                  });
            } else value.append(ch);
          }
          if (!closed) throw error("Unterminated string");
          tokens.add(new Token(value.toString(), true));
        } else if ("()".indexOf(ch) >= 0) {
          tokens.add(new Token(String.valueOf(ch), false));
          i++;
        } else if ("=!<>&|".indexOf(ch) >= 0) {
          String op = i + 1 < expression.length() ? expression.substring(i, i + 2) : "";
          if (Set.of("==", "!=", "<=", ">=", "&&", "||").contains(op)) i += 2;
          else {
            op = String.valueOf(ch);
            i++;
          }
          if (!Set.of("==", "!=", "<=", ">=", "<", ">", "&&", "||").contains(op))
            throw error("Unsupported operator");
          tokens.add(new Token(op, false));
        } else {
          int start = i;
          while (i < expression.length()
              && !Character.isWhitespace(expression.charAt(i))
              && "()=!<>&|\"'".indexOf(expression.charAt(i)) < 0) i++;
          if (start == i) throw error("Invalid token");
          tokens.add(new Token(expression.substring(start, i), false));
        }
        if (tokens.size() > 512) throw error("Rule exceeds 512 tokens");
      }
    }

    Node parse() {
      Node node = or(0);
      if (position != tokens.size()) throw error("Unexpected trailing token");
      return node;
    }

    Node or(int depth) {
      List<Node> parts = new ArrayList<>();
      parts.add(and(depth));
      while (accept("||")) parts.add(and(depth));
      return context -> {
        for (Node n : parts) if (n.test(context)) return true;
        return false;
      };
    }

    Node and(int depth) {
      List<Node> parts = new ArrayList<>();
      parts.add(primary(depth));
      while (accept("&&")) parts.add(primary(depth));
      return context -> {
        for (Node n : parts) if (!n.test(context)) return false;
        return true;
      };
    }

    Node primary(int depth) {
      if (depth > 32) throw error("Rule nesting exceeds 32 levels");
      if (accept("(")) {
        Node result = or(depth + 1);
        if (!accept(")")) throw error("Missing closing parenthesis");
        return result;
      }
      Token field = take();
      if (field.quoted()
          || !field.text().matches("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*"))
        throw error("Expected a field path");
      Token operator = take();
      if (operator.quoted() || !Set.of("==", "!=", "<=", ">=", "<", ">").contains(operator.text()))
        throw error("Expected comparison operator");
      Token value = take();
      if (!value.quoted()
          && Set.of("(", ")", "&&", "||", "==", "!=", "<=", ">=", "<", ">").contains(value.text()))
        throw error("Expected a literal");
      Object expected = literal(value);
      return context -> compare(read(context, field.text()), operator.text(), expected);
    }

    boolean accept(String text) {
      if (position < tokens.size()
          && !tokens.get(position).quoted()
          && text.equals(tokens.get(position).text())) {
        position++;
        return true;
      }
      return false;
    }

    Token take() {
      if (position >= tokens.size()) throw error("Incomplete expression");
      return tokens.get(position++);
    }

    IllegalArgumentException error(String message) {
      return new IllegalArgumentException(message + " near token " + position);
    }
  }

  private static Object literal(Token token) {
    if (token.quoted()) return token.text();
    return switch (token.text()) {
      case "null" -> null;
      case "true" -> Boolean.TRUE;
      case "false" -> Boolean.FALSE;
      default -> {
        try {
          yield new BigDecimal(token.text());
        } catch (NumberFormatException ignored) {
          if (!token.text().matches("[A-Za-z_][A-Za-z0-9_]*"))
            throw new IllegalArgumentException("Invalid literal");
          yield token.text();
        }
      }
    };
  }

  private static boolean compare(Object actual, String operator, Object expected) {
    if ("==".equals(operator) || "!=".equals(operator)) {
      boolean equal;
      if (actual instanceof Number && expected instanceof Number)
        equal = number(actual).compareTo(number(expected)) == 0;
      else if (actual instanceof Boolean && expected instanceof String)
        equal = actual.toString().equals(expected);
      else if (actual instanceof String && expected instanceof Boolean)
        equal = expected.toString().equals(actual);
      else if (actual instanceof Enum<?> value && expected instanceof String)
        equal = value.name().equals(expected);
      else if (actual instanceof String && expected instanceof Enum<?> value)
        equal = value.name().equals(actual);
      else equal = Objects.equals(actual, expected);
      return "==".equals(operator) ? equal : !equal;
    }
    if (actual == null || expected == null) return false;
    int order = number(actual).compareTo(number(expected));
    return switch (operator) {
      case ">" -> order > 0;
      case "<" -> order < 0;
      case ">=" -> order >= 0;
      case "<=" -> order <= 0;
      default -> false;
    };
  }

  private static BigDecimal number(Object value) {
    if (!(value instanceof Number) && !(value instanceof String))
      throw new IllegalArgumentException("Numeric value required");
    return new BigDecimal(value.toString());
  }

  private static Object read(Object context, String path) {
    Object value = context;
    for (String field : path.split("\\.")) {
      if (value == null) return null;
      if (value instanceof Map<?, ?> map) {
        value = map.get(field);
        continue;
      }
      value = readProperty(value, field);
    }
    return value;
  }

  private static Object readProperty(Object target, String field) {
    Class<?> cls = target.getClass();
    // 1. Public non-static field
    try {
      var member = cls.getField(field);
      if (!Modifier.isStatic(member.getModifiers())) {
        return member.get(target);
      }
    } catch (ReflectiveOperationException ignored) {
    }
    // 2. Java record accessor (field()) or JavaBean getter (getField() / isField())
    String cap = Character.toUpperCase(field.charAt(0)) + field.substring(1);
    for (String candidate : List.of(field, "get" + cap, "is" + cap)) {
      try {
        var method = cls.getMethod(candidate);
        if (method.getParameterCount() == 0
            && Modifier.isPublic(method.getModifiers())
            && !Modifier.isStatic(method.getModifiers())
            && method.getDeclaringClass() != Object.class) {
          if (!method.canAccess(target)) {
            method.trySetAccessible();
          }
          return method.invoke(target);
        }
      } catch (ReflectiveOperationException ignored) {
      }
    }
    return null;
  }
}
