package com.damn.anotherglass.shared.voice;

import java.io.Serializable;

/**
 * Sent to Glass when the wearer asked for the assistant of the phone. Glass has to open it, as a
 * Bluetooth headset does: the phone would do it without the sound of Glass.
 */
public class OpenAssistantData implements Serializable {
}
