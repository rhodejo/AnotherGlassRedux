package com.damn.anotherglass.shared.notifications;

import java.io.Serializable;

/**
 * An answer to a notification, see {@link NotificationData#canReply}. The phone reports back with
 * {@link com.damn.anotherglass.shared.contacts.OutgoingStatusData}.
 */
public class NotificationReplyData implements Serializable {
    /** Comes back with the status */
    public int id;
    public String key;
    public String text;

    public NotificationReplyData() {
    }

    public NotificationReplyData(int id, String key, String text) {
        this.id = id;
        this.key = key;
        this.text = text;
    }
}
