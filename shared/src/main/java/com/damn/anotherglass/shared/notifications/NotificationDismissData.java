package com.damn.anotherglass.shared.notifications;

import java.io.Serializable;

/** Sent from Glass when the wearer dismisses a notification, to clear it on the phone too. */
public class NotificationDismissData implements Serializable {
    public final String key;

    public NotificationDismissData(String key) {
        this.key = key;
    }
}
