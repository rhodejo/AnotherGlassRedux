package com.damn.anotherglass.shared.voice;

import java.io.Serializable;

/** What the assistant of the phone answers. Sent again when there is more of it. */
public class AssistantAnswerData implements Serializable {

    public String text;
    /** It is complete, and not being spoken anymore */
    public boolean last;
    /** The assistant expects a reply */
    public boolean question;

    public AssistantAnswerData() {
    }

    public AssistantAnswerData(String text, boolean last, boolean question) {
        this.text = text;
        this.last = last;
        this.question = question;
    }
}
