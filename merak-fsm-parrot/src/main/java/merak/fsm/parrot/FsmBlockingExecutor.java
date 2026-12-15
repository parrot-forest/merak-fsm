package merak.fsm.parrot;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Dedicated bounded executor (bounded thread count + bounded backpressure queue) for synchronous
 * {@code StateMachineEngine} calls so Akka actor threads are never blocked and {@code parrotDrain()}
 * can wait cleanly for in-flight transitions without affecting sibling components.
 */
public final class FsmBlockingExecutor implements AutoCloseable {
  public static final int DEFAULT_QUEUE_CAPACITY = 256;
  private static final FsmBlockingExecutor SHARED = new FsmBlockingExecutor(32);

  private final ExecutorService pool;
  private final AtomicInteger inFlight = new AtomicInteger(0);
  private final Object drainLock = new Object();
  private volatile boolean draining = false;
  private CompletableFuture<Void> drainFuture;

  public FsmBlockingExecutor(int threads) {
    this(threads, DEFAULT_QUEUE_CAPACITY);
  }

  public FsmBlockingExecutor(int threads, int queueCapacity) {
    int n = Math.max(1, threads);
    int cap = Math.max(1, queueCapacity);
    AtomicInteger seq = new AtomicInteger(1);
    ThreadPoolExecutor tpe =
        new ThreadPoolExecutor(
            n,
            n,
            30L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(cap),
            r -> {
              Thread t = new Thread(r, "merak-fsm-parrot-" + seq.getAndIncrement());
              t.setDaemon(true);
              return t;
            },
            new ThreadPoolExecutor.AbortPolicy());
    tpe.allowCoreThreadTimeOut(true);
    this.pool = tpe;
  }

  public static FsmBlockingExecutor shared() {
    return SHARED;
  }

  public <T> CompletableFuture<T> submit(Supplier<T> task) {
    synchronized (drainLock) {
      if (draining) {
        return CompletableFuture.failedFuture(
            new IllegalStateException("Merak FSM component is draining"));
      }
      inFlight.incrementAndGet();
    }
    CompletableFuture<T> result = new CompletableFuture<>();
    try {
      pool.execute(
          () -> {
            try {
              result.complete(task.get());
            } catch (Throwable err) {
              result.completeExceptionally(err);
            } finally {
              onTaskComplete();
            }
          });
    } catch (Throwable reject) {
      onTaskComplete();
      result.completeExceptionally(reject);
    }
    return result;
  }

  private void onTaskComplete() {
    if (inFlight.decrementAndGet() == 0) {
      CompletableFuture<Void> toComplete;
      synchronized (drainLock) {
        toComplete = draining ? drainFuture : null;
      }
      if (toComplete != null) toComplete.complete(null);
    }
  }

  public CompletableFuture<Void> drainInFlight() {
    synchronized (drainLock) {
      draining = true;
      if (drainFuture == null) {
        drainFuture = new CompletableFuture<>();
      }
      if (inFlight.get() == 0) {
        drainFuture.complete(null);
      }
      return drainFuture;
    }
  }

  public boolean isDraining() {
    return draining;
  }

  @Override
  public void close() {
    drainInFlight();
    pool.shutdown();
  }
}
