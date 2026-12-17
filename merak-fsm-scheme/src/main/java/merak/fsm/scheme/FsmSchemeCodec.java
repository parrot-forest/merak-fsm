package merak.fsm.scheme;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import merak.fsm.core.StateMachineInstance;
import merak.fsm.core.TransitionResult;
import parrot.lang.scheme.Value;

/** Bidirectional conversion between Scheme {@link Value} and Java/FSM data structures. */
public final class FsmSchemeCodec {
  private static final int MAX_DEPTH = 64;
  public static final Value.Sym NULL_SYMBOL = new Value.Sym("null");

  private FsmSchemeCodec() {}

  public static Value toScheme(Object javaValue) {
    return toScheme(javaValue, 0, Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  private static Value toScheme(Object javaValue, int depth, Set<Object> visiting) {
    if (depth > MAX_DEPTH) {
      throw new IllegalArgumentException("Nested value exceeds maximum depth " + MAX_DEPTH);
    }
    if (javaValue == null) return NULL_SYMBOL;
    if (javaValue instanceof Value v) return v;
    if (javaValue instanceof Boolean b) return Value.bool(b);
    if (javaValue instanceof Integer i) return new Value.Int(i.longValue());
    if (javaValue instanceof Long l) return new Value.Int(l);
    if (javaValue instanceof BigInteger bi) return new Value.Int(bi);
    if (javaValue instanceof Number n) return new Value.Real(n.doubleValue());
    if (javaValue instanceof String s) return new Value.Str(s, false);
    if (javaValue instanceof byte[] bytes) return new Value.Bytes(bytes.clone(), false);
    if (javaValue instanceof Map<?, ?> map) {
      if (!visiting.add(map)) {
        throw new IllegalArgumentException("Cyclic Map detected during Scheme encoding");
      }
      try {
        List<Value> entries = new ArrayList<>(map.size());
        for (Map.Entry<?, ?> entry : map.entrySet()) {
          String key = String.valueOf(entry.getKey());
          entries.add(
              new Value.Pair(
                  new Value.Sym(key), toScheme(entry.getValue(), depth + 1, visiting), false));
        }
        return Value.list(entries, false);
      } finally {
        visiting.remove(map);
      }
    }
    if (javaValue instanceof Iterable<?> iterable) {
      if (!visiting.add(iterable)) {
        throw new IllegalArgumentException("Cyclic Iterable detected during Scheme encoding");
      }
      try {
        List<Value> items = new ArrayList<>();
        for (Object item : iterable) {
          items.add(toScheme(item, depth + 1, visiting));
        }
        return Value.list(items, false);
      } finally {
        visiting.remove(iterable);
      }
    }
    return new Value.Str(String.valueOf(javaValue), false);
  }

  public static Object toJava(Value value) {
    return toJava(value, 0);
  }

  private static Object toJava(Value value, int depth) {
    if (depth > MAX_DEPTH) {
      throw new IllegalArgumentException("Nested Scheme value exceeds maximum depth " + MAX_DEPTH);
    }
    if (value == null || value == Value.UNSPECIFIED) return null;
    if (value instanceof Value.Bool b) return b.value;
    if (value instanceof Value.Str s) return s.text();
    if (value instanceof Value.Sym sym) {
      return "null".equals(sym.name) ? null : sym.name;
    }
    if (value instanceof Value.Bytes bytes) {
      byte[] out = new byte[bytes.length()];
      for (int i = 0; i < out.length; i++) out[i] = (byte) bytes.ref(i);
      return out;
    }
    if (value instanceof Value.Int num) {
      return num.value.bitLength() <= 63 ? num.value.longValue() : num.value;
    }
    if (value instanceof Value.Real real) return real.value;
    if (value instanceof Value.Rat rat) {
      return rat.numerator.doubleValue() / rat.denominator.doubleValue();
    }
    if (value instanceof Value.Vec vec) {
      List<Object> list = new ArrayList<>(vec.length());
      for (int i = 0; i < vec.length(); i++) list.add(toJava(vec.ref(i), depth + 1));
      return list;
    }
    if (value == Value.NIL) return List.of();
    if (value instanceof Value.Pair) {
      if (isAlist(value)) {
        Map<String, Object> map = new LinkedHashMap<>();
        Value cursor = value;
        while (cursor instanceof Value.Pair pair) {
          Value.Pair entry = (Value.Pair) pair.car();
          map.put(asKey(entry.car()), toJava(entry.cdr(), depth + 1));
          cursor = pair.cdr();
        }
        return map;
      }
      List<Object> list = new ArrayList<>();
      Value cursor = value;
      while (cursor instanceof Value.Pair pair) {
        list.add(toJava(pair.car(), depth + 1));
        cursor = pair.cdr();
      }
      if (cursor != Value.NIL) {
        list.add(toJava(cursor, depth + 1));
      }
      return list;
    }
    return value.toString();
  }

  @SuppressWarnings("unchecked")
  public static Map<String, Object> toMap(Value value) {
    if (value == null || value == Value.NIL || value == Value.FALSE) {
      return new LinkedHashMap<>();
    }
    if (!isAlist(value)) {
      throw new IllegalArgumentException("Expected Scheme alist, got: " + value);
    }
    Object converted = toJava(value, 0);
    return converted instanceof Map<?, ?> m
        ? new LinkedHashMap<>((Map<String, Object>) m)
        : new LinkedHashMap<>();
  }

  public static String asKey(Value value) {
    if (value instanceof Value.Sym sym) return sym.name;
    if (value instanceof Value.Str str) return str.text();
    throw new IllegalArgumentException("Expected symbol or string key, got: " + value);
  }

  public static boolean isAlist(Value value) {
    if (!(value instanceof Value.Pair)) return false;
    Value cursor = value;
    while (cursor instanceof Value.Pair pair) {
      if (!(pair.car() instanceof Value.Pair entry)) return false;
      if (!(entry.car() instanceof Value.Sym || entry.car() instanceof Value.Str)) return false;
      cursor = pair.cdr();
    }
    return cursor == Value.NIL;
  }

  public static <S> Value snapshotToScheme(
      StateMachineInstance<S, Map<String, Object>> instance, Function<S, String> stateName) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("instance-id", instance.getInstanceId());
    map.put("machine-id", instance.getMachineId());
    map.put(
        "state",
        instance.getCurrentState() == null ? null : stateName.apply(instance.getCurrentState()));
    map.put("status", instance.getStatus() == null ? null : instance.getStatus().name());
    map.put("version", instance.getVersion());
    map.put("context", instance.getContext() == null ? Map.of() : instance.getContext());
    map.put("outputs", instance.getOutputs() == null ? List.of() : instance.getOutputs());
    return toScheme(map);
  }

  public static <S> Value transitionToScheme(
      TransitionResult<S> result,
      StateMachineInstance<S, Map<String, Object>> latest,
      Function<S, String> stateName) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("transitioned", result.isTransitioned());
    map.put("completed", result.isCompleted());
    map.put("duplicate", result.isDuplicate());
    map.put(
        "from-state",
        result.getFromState() == null ? null : stateName.apply(result.getFromState()));
    map.put("to-state", result.getToState() == null ? null : stateName.apply(result.getToState()));
    map.put("outputs", result.getOutputs() == null ? List.of() : result.getOutputs());
    map.put("error", result.getErrorMessage());
    if (latest != null) {
      map.put("status", latest.getStatus() == null ? null : latest.getStatus().name());
      map.put("version", latest.getVersion());
      map.put("context", latest.getContext() == null ? Map.of() : latest.getContext());
    }
    return toScheme(map);
  }
}
