package com.damn.anotherglass.shared.translate;

import com.damn.anotherglass.shared.rpc.Attachment;

import java.io.Serializable;

/**
 * What the camera of Glass sees. The phone answers each one with a {@link TranslationData}, and
 * Glass waits for it before it sends the next one.
 */
public class TranslateFrameData implements Serializable, Attachment {

    /** Comes back with the translation */
    public int id;
    /** JPEG. null if Glass has only opened its camera, and the phone should get ready */
    public byte[] image;
    /** The wearer has stopped the picture to read it, so there will be no better one */
    public boolean still;

    public TranslateFrameData() {
    }

    public TranslateFrameData(int id, byte[] image, boolean still) {
        this.id = id;
        this.image = image;
        this.still = still;
    }

    @Override
    public byte[] getAttachment() {
        return image;
    }

    @Override
    public void setAttachment(byte[] data) {
        image = data;
    }
}
