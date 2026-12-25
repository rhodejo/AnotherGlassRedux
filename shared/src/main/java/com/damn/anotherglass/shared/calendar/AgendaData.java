package com.damn.anotherglass.shared.calendar;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/** What is planned for the next days. */
public class AgendaData implements Serializable {
    /** False if the phone may not share its calendar */
    public boolean enabled;
    /** Show it now, the wearer has asked for it by voice */
    public boolean open;
    public List<AgendaEvent> events = new ArrayList<>();
}
