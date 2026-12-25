package com.damn.anotherglass.shared.voice;

import java.io.Serializable;

/**
 * A phrase spoken to Glass ("ok glass, make a request ...") forwarded to the phone,
 * which interprets it (navigation / media transport) and acts.
 */
public class VoiceCommandData implements Serializable {

    public String phrase;
    public long timestamp;

    public VoiceCommandData() {
    }

    public VoiceCommandData(String phrase) {
        this.phrase = phrase;
        this.timestamp = System.currentTimeMillis();
    }
}
