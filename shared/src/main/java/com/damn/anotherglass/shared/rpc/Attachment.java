package com.damn.anotherglass.shared.rpc;

/**
 * A payload with a lot of data, such as a picture. It is sent as it is after the message, a text
 * would take a third more: that is noticeable over Bluetooth.
 */
public interface Attachment {
    byte[] getAttachment();

    void setAttachment(byte[] data);
}
