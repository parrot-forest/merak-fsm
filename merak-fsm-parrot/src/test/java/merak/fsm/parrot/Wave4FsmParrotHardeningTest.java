package merak.fsm.parrot;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import merak.fsm.scheme.FsmSchemeCodec;
import org.junit.jupiter.api.Test;
import parrot.lang.scheme.EngineSecurityPolicy;
import parrot.lang.scheme.Reader;
import parrot.lang.scheme.Value;

/**
 * Wave 4 verification for merak-fsm-parrot: +datum wrapAsyncReply/Error & isolated executor drain.
 */
class Wave4FsmParrotHardeningTest {

  @Test
  void wrapAsyncReplyAndErrorSupportDatumEnvelopesWithoutJsonCrash() {
    byte[] innerDatum =
        "((machineId . \"ord\") (instanceId . \"i1\") (state . \"PAID\"))"
            .getBytes(StandardCharsets.UTF_8);
    byte[] wrapped =
        FsmWireCodec.wrapAsyncReply(
            "corr-99", FsmWireCodec.TYPE_SNAPSHOT + FsmWireCodec.DATUM_SUFFIX, innerDatum);
    Value parsed =
        Reader.readDatum(
            "reply.sexp",
            new String(wrapped, StandardCharsets.UTF_8),
            EngineSecurityPolicy.dataOnly().resourceLimits());
    Map<String, Object> env = FsmSchemeCodec.toMap(parsed);
    assertEquals("corr-99", env.get("correlationId"));
    assertEquals(Boolean.TRUE, env.get("ok"));
    assertEquals(FsmWireCodec.TYPE_SNAPSHOT + FsmWireCodec.DATUM_SUFFIX, env.get("typeKey"));
    @SuppressWarnings("unchecked")
    Map<String, Object> body = (Map<String, Object>) env.get("body");
    assertEquals("PAID", body.get("state"));

    byte[] wrappedErr =
        FsmWireCodec.wrapAsyncError(
            "corr-100",
            new FsmWireCodec.WireErrorException(404, "fsm.instance-not-found", false, "missing"),
            true);
    Value parsedErr =
        Reader.readDatum(
            "err.sexp",
            new String(wrappedErr, StandardCharsets.UTF_8),
            EngineSecurityPolicy.dataOnly().resourceLimits());
    Map<String, Object> errEnv = FsmSchemeCodec.toMap(parsedErr);
    assertEquals("corr-100", errEnv.get("correlationId"));
    assertEquals(Boolean.FALSE, errEnv.get("ok"));
    assertEquals(404L, errEnv.get("code"));
  }

  @Test
  void drainingOneComponentExecutorDoesNotPoisonSiblingComponent() throws Exception {
    FsmEngineComponent c1 = new FsmEngineComponent();
    FsmEngineComponent c2 = new FsmEngineComponent();
    c1.parrotDrain().get(5, TimeUnit.SECONDS);
    // Component c2 MUST still be healthy and able to drain independently
    assertDoesNotThrow(() -> c2.parrotDrain().get(5, TimeUnit.SECONDS));
  }
}
