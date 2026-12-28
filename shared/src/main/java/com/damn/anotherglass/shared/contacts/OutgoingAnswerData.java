package com.damn.anotherglass.shared.contacts;

import java.io.Serializable;

/** The wearer has confirmed an {@link OutgoingData}. */
public class OutgoingAnswerData implements Serializable {
    public int id;
    /** Of {@link OutgoingData#options} */
    public int option;
    /** The message as the wearer has seen it, null for a call */
    public String text;
    /** Call or Text, if it was Any */
    public OutgoingData.Kind kind;
    /** Glass can dial itself, then the sound of the call is on Glass */
    public boolean canDial;

    public OutgoingAnswerData() {
    }

    public OutgoingAnswerData(int id, int option, OutgoingData.Kind kind, String text, boolean canDial) {
        this.id = id;
        this.option = option;
        this.kind = kind;
        this.text = text;
        this.canDial = canDial;
    }
}
