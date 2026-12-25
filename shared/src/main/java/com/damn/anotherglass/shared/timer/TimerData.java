package com.damn.anotherglass.shared.timer;

import java.io.Serializable;

/** Asks Glass to change its timer. The timer runs on Glass, without the phone. */
public class TimerData implements Serializable {

    public enum Action implements Serializable {
        /** Replaces the one that runs */
        Start,
        Cancel,
        /** Lets the wearer choose how long */
        Pick
    }

    public Action action;
    public long durationMs;

    public TimerData() {
    }

    public TimerData(Action action, long durationMs) {
        this.action = action;
        this.durationMs = durationMs;
    }
}
