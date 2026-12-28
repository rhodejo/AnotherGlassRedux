package com.damn.anotherglass.shared.contacts;

import java.io.Serializable;

/** What has become of a call, message or reply that Glass has sent to the phone. */
public class OutgoingStatusData implements Serializable {
    public int id;
    public boolean done;
    /** What went wrong, ready to be shown. null if it is done */
    public String error;
    /** Glass has to dial this number now, null if there is nothing left to do */
    public String dial;

    public OutgoingStatusData() {
    }

    public OutgoingStatusData(int id, boolean done, String error) {
        this.id = id;
        this.done = done;
        this.error = error;
    }
}
