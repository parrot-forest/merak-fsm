package merak.fsm.definition;

import java.util.*;

/**
 * Pure zero-dependency JSON frontend feeding {@link StateMachineDocumentCompiler}.
 *
 * <p>Guarantees that JSON and Scheme FSM definitions compile through the exact same {@link
 * StateMachineDocumentCompiler} IR compiler with 100% feature parity.
 *
 * @author zshuo336@gmail.com
 */
public final class JsonStateMachineCodec {
  private static final int MAX_DEPTH = 64;
  private static final int MAX_BYTES = 1_048_576;

  private JsonStateMachineCodec() {}

  public static StateMachineDefinition<String> parseStringStates(String json) {
    return parseStringStates(json, StateMachineDocumentCompiler.CompileOptions.coreOnly());
  }

  public static StateMachineDefinition<String> parseStringStates(
      String json, StateMachineDocumentCompiler.CompileOptions options) {
    Map<String, Object> doc = parseJsonObject(json);
    return StateMachineDocumentCompiler.compileStringStates(doc, options);
  }

  public static <E extends Enum<E>> StateMachineDefinition<E> parseEnumStates(
      String json, Class<E> enumClass) {
    return parseEnumStates(json, enumClass, StateMachineDocumentCompiler.CompileOptions.coreOnly());
  }

  public static <E extends Enum<E>> StateMachineDefinition<E> parseEnumStates(
      String json, Class<E> enumClass, StateMachineDocumentCompiler.CompileOptions options) {
    Map<String, Object> doc = parseJsonObject(json);
    return StateMachineDocumentCompiler.compileEnumStates(doc, enumClass, options);
  }

  @SuppressWarnings("unchecked")
  public static Map<String, Object> parseJsonObject(String json) {
    Objects.requireNonNull(json, "json");
    if (json.length() > MAX_BYTES) {
      throw new IllegalArgumentException("JSON document exceeds max size " + MAX_BYTES);
    }
    Parser p = new Parser(json);
    Object parsed = p.parseValue(0);
    p.skipWs();
    if (p.pos != p.src.length()) {
      throw new IllegalArgumentException("Unexpected trailing characters in JSON at pos " + p.pos);
    }
    if (!(parsed instanceof Map<?, ?> map)) {
      throw new IllegalArgumentException("Top-level FSM JSON must be an object");
    }
    return (Map<String, Object>) map;
  }

  private static final class Parser {
    final String src;
    int pos;

    Parser(String src) {
      this.src = src;
    }

    Object parseValue(int depth) {
      if (depth > MAX_DEPTH) {
        throw new IllegalArgumentException("JSON nesting exceeds max depth " + MAX_DEPTH);
      }
      skipWs();
      if (pos >= src.length()) throw new IllegalArgumentException("Unexpected end of JSON");
      char c = src.charAt(pos);
      return switch (c) {
        case '{' -> parseObject(depth + 1);
        case '[' -> parseArray(depth + 1);
        case '"' -> parseString();
        case 't' -> parseLiteral("true", Boolean.TRUE);
        case 'f' -> parseLiteral("false", Boolean.FALSE);
        case 'n' -> parseLiteral("null", null);
        default -> {
          if (c == '-' || (c >= '0' && c <= '9')) yield parseNumber();
          throw new IllegalArgumentException("Unexpected JSON character '" + c + "' at pos " + pos);
        }
      };
    }

    Map<String, Object> parseObject(int depth) {
      expect('{');
      Map<String, Object> map = new LinkedHashMap<>();
      skipWs();
      if (peek('}')) {
        pos++;
        return map;
      }
      while (true) {
        skipWs();
        String key = parseString();
        skipWs();
        expect(':');
        Object val = parseValue(depth);
        map.put(key, val);
        skipWs();
        if (peek(',')) {
          pos++;
          continue;
        }
        expect('}');
        return map;
      }
    }

    List<Object> parseArray(int depth) {
      expect('[');
      List<Object> list = new ArrayList<>();
      skipWs();
      if (peek(']')) {
        pos++;
        return list;
      }
      while (true) {
        list.add(parseValue(depth));
        skipWs();
        if (peek(',')) {
          pos++;
          continue;
        }
        expect(']');
        return list;
      }
    }

    String parseString() {
      expect('"');
      StringBuilder sb = new StringBuilder();
      while (pos < src.length()) {
        char c = src.charAt(pos++);
        if (c == '"') return sb.toString();
        if (c == '\\') {
          if (pos >= src.length()) throw new IllegalArgumentException("Unterminated escape");
          char esc = src.charAt(pos++);
          switch (esc) {
            case '"', '\\', '/' -> sb.append(esc);
            case 'b' -> sb.append('\b');
            case 'f' -> sb.append('\f');
            case 'n' -> sb.append('\n');
            case 'r' -> sb.append('\r');
            case 't' -> sb.append('\t');
            case 'u' -> {
              if (pos + 4 > src.length()) throw new IllegalArgumentException("Invalid \\u escape");
              sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
              pos += 4;
            }
            default -> throw new IllegalArgumentException("Invalid escape \\" + esc);
          }
        } else if (c < 0x20) {
          throw new IllegalArgumentException("Unescaped control character in JSON string");
        } else {
          sb.append(c);
        }
      }
      throw new IllegalArgumentException("Unterminated JSON string");
    }

    Number parseNumber() {
      int start = pos;
      if (peek('-')) pos++;
      while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
      boolean floating = false;
      if (peek('.')) {
        floating = true;
        pos++;
        while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
      }
      if (pos < src.length() && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
        floating = true;
        pos++;
        if (pos < src.length() && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) pos++;
        while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
      }
      String num = src.substring(start, pos);
      return floating ? Double.parseDouble(num) : Long.parseLong(num);
    }

    Object parseLiteral(String expected, Object value) {
      if (!src.startsWith(expected, pos)) {
        throw new IllegalArgumentException("Expected " + expected + " at pos " + pos);
      }
      pos += expected.length();
      return value;
    }

    void skipWs() {
      while (pos < src.length()) {
        char c = src.charAt(pos);
        if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
        else break;
      }
    }

    boolean peek(char c) {
      return pos < src.length() && src.charAt(pos) == c;
    }

    void expect(char c) {
      if (pos >= src.length() || src.charAt(pos) != c) {
        throw new IllegalArgumentException("Expected '" + c + "' at pos " + pos);
      }
      pos++;
    }
  }
}
