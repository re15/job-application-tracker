package com.jobtracker.calendar;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Minimal RFC 5545 (iCalendar) writer: CRLF line endings, text escaping and 75-octet line folding,
 * which Google Calendar, Outlook and Apple Calendar all require for reliable parsing.
 */
public final class IcsWriter {

    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC);

    public record Event(String uid, Instant start, Instant end, String summary, String location, String description,
            Instant stamp) {
    }

    private final StringBuilder out = new StringBuilder();

    private IcsWriter() {
    }

    public static String calendar(String name, List<Event> events) {
        IcsWriter w = new IcsWriter();
        w.line("BEGIN:VCALENDAR");
        w.line("VERSION:2.0");
        w.line("PRODID:-//Job Application Tracker//EN");
        w.line("CALSCALE:GREGORIAN");
        w.line("METHOD:PUBLISH");
        w.line("X-WR-CALNAME:" + escape(name));
        w.line("REFRESH-INTERVAL;VALUE=DURATION:PT1H");
        w.line("X-PUBLISHED-TTL:PT1H");
        for (Event e : events) {
            w.line("BEGIN:VEVENT");
            w.line("UID:" + e.uid());
            w.line("DTSTAMP:" + UTC.format(e.stamp()));
            w.line("DTSTART:" + UTC.format(e.start()));
            w.line("DTEND:" + UTC.format(e.end()));
            w.line("SUMMARY:" + escape(e.summary()));
            if (e.location() != null && !e.location().isBlank()) {
                w.line("LOCATION:" + escape(e.location()));
            }
            if (e.description() != null && !e.description().isBlank()) {
                w.line("DESCRIPTION:" + escape(e.description()));
            }
            w.line("BEGIN:VALARM");
            w.line("ACTION:DISPLAY");
            w.line("DESCRIPTION:" + escape(e.summary()));
            w.line("TRIGGER:-PT30M");
            w.line("END:VALARM");
            w.line("END:VEVENT");
        }
        w.line("END:VCALENDAR");
        return w.out.toString();
    }

    /** Backslash, semicolon, comma and newlines must be escaped in TEXT values. */
    static String escape(String text) {
        return text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n");
    }

    /** Lines longer than 75 octets are folded: CRLF followed by a single space. Never splits a UTF-8 character. */
    private void line(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 75) {
            out.append(content).append("\r\n");
            return;
        }
        int lineBytes = 0;
        int limit = 75;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < content.length(); ) {
            int cp = content.codePointAt(i);
            int len = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if (lineBytes + len > limit) {
                out.append(current).append("\r\n ");
                current.setLength(0);
                lineBytes = 0;
                limit = 74; // continuation lines start with a space
            }
            current.appendCodePoint(cp);
            lineBytes += len;
            i += Character.charCount(cp);
        }
        out.append(current).append("\r\n");
    }
}
