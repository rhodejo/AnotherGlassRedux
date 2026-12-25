package com.damn.anotherglass.shared.calendar;

import java.io.Serializable;

/** An event of the calendar. The texts are ready to be shown, in the format of the phone. */
public class AgendaEvent implements Serializable {
    /** "Today" */
    public String day;
    /** "9:00 AM - 10:00 AM" */
    public String time;
    public String title;
    /** null if there is none */
    public String location;
    /** Of the calendar, ARGB */
    public int color;
}
