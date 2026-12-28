package com.damn.anotherglass.shared.rpc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OutboxTest {

    private static RPCMessage message(String service) {
        return new RPCMessage(service, null);
    }

    private static long awaitMs(Outbox outbox) throws InterruptedException {
        long started = System.nanoTime();
        outbox.await();
        return (System.nanoTime() - started) / 1_000_000;
    }

    @Test
    public void keepsTheOrder() throws InterruptedException {
        Outbox outbox = new Outbox();
        for (int i = 0; i < 3; i++) outbox.add(message("" + i));
        for (int i = 0; i < 3; i++) {
            outbox.await();
            outbox.add(message("later"));
            assertEquals("" + i, outbox.take().service);
        }
    }

    @Test
    public void doesNotWaitWithAMessage() throws InterruptedException {
        Outbox outbox = new Outbox();
        new Thread(() -> {
            try {
                Thread.sleep(20);
            } catch (InterruptedException ignored) {
            }
            outbox.add(message("a"));
        }).start();
        assertTrue(awaitMs(outbox) < 90);
        assertEquals(1, outbox.size());
    }

    @Test
    public void looksForDataMoreOftenWhenItIsExpected() throws InterruptedException {
        Outbox outbox = new Outbox();
        assertTrue(awaitMs(outbox) >= 95);
        outbox.expectData();
        assertTrue(awaitMs(outbox) < 90);
    }
}
