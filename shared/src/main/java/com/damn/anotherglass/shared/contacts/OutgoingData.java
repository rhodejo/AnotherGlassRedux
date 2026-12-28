package com.damn.anotherglass.shared.contacts;

import com.damn.anotherglass.shared.BinaryData;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * The wearer wants to call or text somebody. Glass shows it, and answers with an
 * {@link OutgoingAnswerData} once it is confirmed: nothing happens without it.
 */
public class OutgoingData implements Serializable {

    public enum Kind implements Serializable {
        Call, Text,
        /** The wearer decides after picking somebody */
        Any
    }

    /** Who it could be. Glass only gets the number of the one it calls. */
    public static class Option implements Serializable {
        public String name;
        /** "Mobile" */
        public String label;
        /** A small one, null if there is none */
        public BinaryData photo;

        public Option() {
        }

        public Option(String name, String label) {
            this.name = name;
            this.label = label;
        }
    }

    /** Comes back with the answer */
    public int id;
    public Kind kind;
    /** At least one */
    public List<Option> options = new ArrayList<>();
    /** The message, null if it still has to be said */
    public String text;
    /** Nobody was named: these are the starred contacts, so one has to be picked even if it is the only one */
    public boolean pick;
}
