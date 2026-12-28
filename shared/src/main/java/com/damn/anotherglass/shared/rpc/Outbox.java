package com.damn.anotherglass.shared.rpc;

import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;

/**
 * Messages that wait to be sent. The thread of a connection also waits here between looking for
 * new data, so what is added is sent at once.
 */
public class Outbox extends LinkedBlockingDeque<RPCMessage> {

    private static final long EXPECTING_NS = TimeUnit.MILLISECONDS.toNanos(2500);
    private static final long EXPECTING_WAIT_MS = 10;
    // looking for data all the time would take power
    private static final long IDLE_WAIT_MS = 100;

    private volatile boolean mExpecting;
    private volatile long mExpectingSince;

    /** Data can arrive soon: an answer, or the next part of the same. */
    public void expectData() {
        mExpectingSince = System.nanoTime();
        mExpecting = true;
    }

    /** Returns when there is something to send, or it is time to look for data. One thread only. */
    public void await() throws InterruptedException {
        if (mExpecting && System.nanoTime() - mExpectingSince > EXPECTING_NS)
            mExpecting = false;
        RPCMessage next = pollFirst(mExpecting ? EXPECTING_WAIT_MS : IDLE_WAIT_MS, TimeUnit.MILLISECONDS);
        if (null != next)
            addFirst(next);
    }
}
