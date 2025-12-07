package merak.fsm.core;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.time.temporal.TemporalAccessor;
import java.util.*;
import merak.fsm.spi.ContextAdapter;

/**
 * Defensive copying for data contexts; never reflects into application objects.
 *
 * @author zshuo336@gmail.com
 */
public final class ContextValues {
  private ContextValues() {}

  public static Object copy(Object value) {
    return copy(value, 0);
  }

  private static Object copy(Object value, int depth) {
    if (depth > 64)
      throw new IllegalArgumentException("Context nesting exceeds 64 levels or contains a cycle");
    if (value == null
        || value instanceof String
        || value instanceof Boolean
        || value instanceof Character
        || value instanceof Byte
        || value instanceof Short
        || value instanceof Integer
        || value instanceof Long
        || value instanceof Float
        || value instanceof Double
        || value instanceof BigDecimal
        || value instanceof BigInteger
        || value instanceof Enum<?>
        || value instanceof UUID
        || value instanceof TemporalAccessor
            && value.getClass().getPackageName().equals("java.time")
        || value instanceof Duration) return value;
    if (value instanceof Map<?, ?> map) {
      Map<Object, Object> result = new LinkedHashMap<>();
      map.forEach((key, item) -> result.put(copy(key, depth + 1), copy(item, depth + 1)));
      return result;
    }
    if (value instanceof List<?> list) {
      List<Object> result = new ArrayList<>();
      list.forEach(item -> result.add(copy(item, depth + 1)));
      return result;
    }
    if (value instanceof Set<?> set) {
      Set<Object> result = new LinkedHashSet<>();
      set.forEach(item -> result.add(copy(item, depth + 1)));
      return result;
    }
    throw new IllegalArgumentException(
        "Unsupported mutable context value: "
            + value.getClass().getName()
            + "; provide a ContextAdapter for application objects");
  }

  public static <C> ContextAdapter<C> mapAdapter() {
    return new ContextAdapter<>() {
      @SuppressWarnings("unchecked")
      public C copy(C context) {
        if (context == null) return null;
        return (C) ContextValues.copy(context);
      }

      @SuppressWarnings("unchecked")
      public void apply(C context, Map<String, Object> updates) {
        if (updates == null || updates.isEmpty()) return;
        if (!(context instanceof Map<?, ?>))
          throw new IllegalArgumentException("Map context required");
        ((Map<String, Object>) context).putAll((Map<String, Object>) ContextValues.copy(updates));
      }
    };
  }
}
