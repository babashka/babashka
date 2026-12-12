# ADR 0008: no hard stop for nREPL interrupt

## Status

Recorded 2026-12-12. Rejected on speed and size.

## Context

nREPL's `interrupt` op calls `Thread.interrupt` and, 5 s later, stops a thread
that is still alive with `Thread.stop` or the JVMTI agent. `Thread.stop` throws
`UnsupportedOperationException` since JDK 20 and the agent is absent from the
image. In bb an eval in a CPU loop runs until the process is killed.

A C library does not solve this. `pthread_cancel` ends the thread while
SubstrateVM still lists it and its monitors stay held.

`org.graalvm.nativeimage.Threading.registerRecurringCallback` registers a
callback for the calling thread. It runs at that thread's safepoint checks and
may throw into the interrupted code. The build needs
`-H:+UnlockExperimentalVMOptions -H:+SupportRecurringCallback`.

## Prototype

`nrepl.SessionThread` registers the callback in `run` and `try-stop-thread` in
`nrepl.util.threading` calls `hardStop`.

```java
volatile Throwable pendingStop;

static final class Stopper implements Threading.RecurringCallback {
    final SessionThread thread;
    Stopper(SessionThread thread) { this.thread = thread; }
    public void run(Threading.RecurringCallbackAccess access) {
        Throwable ex = thread.pendingStop;
        if (ex != null) {
            thread.pendingStop = null;
            access.throwException(ex);
        }
    }
}

public void hardStop() { pendingStop = new ThreadDeath(); }

public void run() {
    if (ImageInfo.inImageRuntimeCode()) {
        Threading.registerRecurringCallback(10, TimeUnit.MILLISECONDS, new Stopper(this));
    }
    runFn.invoke();
}
```

The callback must not allocate. A `ConcurrentHashMap` lookup in it fails the
build with `violates restriction NO_ALLOCATION`.

## What it does

macOS aarch64, GraalVM 25.0.4, master `af40ec5b`. Each round starts an eval,
interrupts it, waits for the thread to die and evaluates a form in the same
session.

| eval | stopped, session usable |
|---|---|
| `(while true (println "x"))` | 250 of 250 |
| the same on `*err*` | 250 of 250 |
| `(loop [] (recur))` | 100 of 100 |
| `swap!`, `assoc`, `str`, `ConcurrentHashMap` loops | 100 of 100 each |
| `(locking o (while true))`, lock free afterwards | 100 of 100 |
| `(try (while true) (finally ...))`, `finally` ran | 100 of 100 |
| `(while true (.println System/out "x"))` | failed in 3 of 4 runs, after 2, 4 and 37 stops |

In the failing case the callback threw once and the loop kept running. The
thread spends most of its time in the native `write` and the JNI calls it
makes into the image. The session stayed usable.

Throwing on every 10 ms tick until the thread died stopped that loop too. It
left a lock held twice in about 225 stops, and the session never answered
again.

A standalone image showed the cause of held locks. The exception arrives at a
safepoint poll, and compiled code has an exception handler only around calls.
A `finally` or `synchronized` in the frame of the loop itself is skipped. One
in a calling frame runs.

A thread blocked in a native call is not stopped. Futures started by the eval
keep running.

## Why it was rejected

Every user pays for the flag and only an nREPL session with a runaway eval
gains from it.

Size, same source with and without the flag, identical over three builds each:

| build | code area MB | compilation units | file bytes |
|---|---|---|---|
| without flag | 32.22 | 74,663 | 75,730,800 |
| with flag | 32.73 | 74,672 | 76,244,160 |

Each origin of the code area grew by about 1.6%, `java.base` and the bb jar
alike. The flag makes every safepoint poll larger.

Speed in ms, best of 5 runs, range over three builds each:

| workload | without flag | with flag | median |
|---|---|---|---|
| `assoc` loop | 354-358 | 369-377 | +5.3% |
| `reduce` over `map` | 131-132 | 137-139 | +5.3% |
| JSON round trip | 56 | 58-59 | +3.6% |
| `sort` | 1167-1216 | 1197-1209 | +2.0% |
| `fib` | 56 | 56-57 | +1.8% |
| `str/join` | 102-104 | 103-107 | +1.0% |
| `loop` with `inc` | 303-305 | 306-312 | +0.7% |
| `try` with `catch` | 77-78 | 77 | 0% |
| startup, microseconds | 9121-10540 | 10156-10366 | +0.7% |

The first three rows are outside build noise.

## Decision

bb builds without `SupportRecurringCallback`. `interrupt` keeps calling
`Thread.interrupt` only.

A stop flag read by sci at loop and call boundaries, for nREPL evals only, was
not measured. It cannot stop a loop in compiled code such as
`(reduce + (range))`.

Revisit when GraalVM offers the callback without a cost on every safepoint
poll.
