package com.hragent.dto.voice;

/** A bookable interview slot returned to the frontend for click-to-select. */
public record SlotOption(
        String label,      // human-readable: "Thursday, May 8 at 10:00 AM IST"
        String slotStart,  // ISO-8601: "2025-05-08T10:00:00+05:30"
        String slotEnd     // ISO-8601: "2025-05-08T10:30:00+05:30"
) {}
