package com.damn.anotherglass.shared.gps;

import com.damn.anotherglass.shared.BinaryData;

import java.io.Serializable;

/**
 * Map around the phone. It is drawn on the phone: Glass often has no internet, and its Android
 * version is too old for the encryption that map servers require.
 */
public class MapImage implements Serializable {
    /** null to remove the map */
    public BinaryData image;

    public MapImage() {
    }

    public MapImage(BinaryData image) {
        this.image = image;
    }
}
