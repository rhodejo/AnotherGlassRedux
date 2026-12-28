package com.damn.anotherglass.shared.voice;

import java.io.Serializable;

/** A piece of what the wearer is saying, sent while they speak. */
public class VoiceAudioData implements Serializable {

    /** Mono, 16 bit, little endian */
    public static final int SAMPLE_RATE = 16000;

    /** Different for every command */
    public int session;
    public byte[] pcm;
    /** Nothing more will be sent in this session */
    public boolean last;
    /** The wearer changed their mind, ignore the whole session */
    public boolean cancelled;
    /** Only wanted as text, it is a message and not a command. The same for the whole session */
    public boolean dictation;

    public VoiceAudioData() {
    }

    public VoiceAudioData(int session, byte[] pcm, boolean last, boolean cancelled) {
        this.session = session;
        this.pcm = pcm;
        this.last = last;
        this.cancelled = cancelled;
    }
}
