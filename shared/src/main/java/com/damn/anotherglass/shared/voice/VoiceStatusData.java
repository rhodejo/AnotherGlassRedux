package com.damn.anotherglass.shared.voice;

import java.io.Serializable;

/** What the phone has understood so far. */
public class VoiceStatusData implements Serializable {

    public enum State implements Serializable {
        /** Text can still change */
        Partial,
        /** Text is final, and the phone is carrying it out */
        Done,
        /** Nothing was understood */
        Failed,
        /** The phone can't recognize speech from Glass */
        Unsupported
    }

    public int session;
    public State state;
    public String text;

    public VoiceStatusData() {
    }

    public VoiceStatusData(int session, State state, String text) {
        this.session = session;
        this.state = state;
        this.text = text;
    }
}
