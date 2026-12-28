package com.damn.anotherglass.shared.translate;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/** What the phone has found in a {@link TranslateFrameData}. */
public class TranslationData implements Serializable {

    public enum State implements Serializable {
        /** There are blocks */
        Translated,
        /** Nothing to read there */
        NoText,
        /** All of it is in the language of the wearer already */
        SameLanguage,
        /** There is text, but the phone is still finding out its language */
        Detecting,
        /** The phone is downloading what it needs for the language */
        Downloading,
        /** It has to be downloaded first, but the phone is not on WiFi */
        NeedsDownload,
        /** The phone can't translate, or not from this language */
        Unsupported
    }

    public int id;
    public State state;
    /** Of the text in the picture, as the phone calls it. null if it isn't known */
    public String language;
    public List<TranslatedBlock> blocks = new ArrayList<>();
}
