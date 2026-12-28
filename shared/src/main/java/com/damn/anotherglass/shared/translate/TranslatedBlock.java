package com.damn.anotherglass.shared.translate;

import java.io.Serializable;

/** A paragraph in the picture. Its place is in parts of the picture, from 0 to 1. */
public class TranslatedBlock implements Serializable {
    public float left;
    public float top;
    public float right;
    public float bottom;
    /** Of the original */
    public int lines;
    public String original;
    public String text;
}
