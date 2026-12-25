package com.damn.anotherglass.shared.navigation;

import com.damn.anotherglass.shared.BinaryData;

import java.io.Serializable;

/**
 * A single turn-by-turn navigation update, forwarded from the phone's Google Maps
 * (or any turn-by-turn app) ongoing notification and rendered as a live card on Glass.
 * <p>
 * The three text lines are heuristic: different Maps versions populate the notification
 * differently, so {@link #maneuver}, {@link #road} and {@link #eta} are best-effort.
 */
public class NavigationData implements Serializable {

    /** False signals navigation has ended; the Glass side should remove the card. */
    public boolean isNavigating;

    /** Primary line: the next maneuver and/or distance, e.g. "Turn right" or "0.2 mi". */
    public String maneuver;

    /** Secondary line: the road / instruction detail, e.g. "onto Main St". */
    public String road;

    /** Tertiary line: ETA / remaining distance, e.g. "12 min \u00b7 3.4 mi". */
    public String eta;

    /** Optional maneuver arrow glyph, as a PNG. */
    public BinaryData icon;

    public long timestamp;
}
