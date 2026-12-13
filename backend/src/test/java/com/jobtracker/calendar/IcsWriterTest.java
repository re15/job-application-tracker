package com.jobtracker.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class IcsWriterTest {

    private static final Instant START = Instant.parse("2026-03-02T09:30:00Z");

    private static String write(String summary, String description) {
        return IcsWriter.calendar("Interviews", List.of(new IcsWriter.Event("interview-1@test", START,
                START.plusSeconds(3600), summary, "Room 4; Floor 2", description, START)));
    }

    @Test
    void usesCrlfAndUtcTimes() {
        String ics = write("Interview: Acme", null);
        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n");
        assertThat(ics.replace("\r\n", "")).doesNotContain("\n");
        assertThat(ics).contains("DTSTART:20260302T093000Z\r\n", "DTEND:20260302T103000Z\r\n");
    }

    @Test
    void escapesTextValues() {
        assertThat(IcsWriter.escape("a,b;c\\d\nnext")).isEqualTo("a\\,b\\;c\\\\d\\nnext");
        assertThat(write("x", null)).contains("LOCATION:Room 4\\; Floor 2");
    }

    @Test
    void foldsLongLinesAt75OctetsWithoutSplittingCharacters() {
        String description = "Ünïcödé ".repeat(40) + "end";
        String ics = write("x", description);
        for (String line : ics.split("\r\n")) {
            assertThat(line.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
        }
        // Unfolding (remove CRLF + space) restores the original value exactly.
        String unfolded = ics.replace("\r\n ", "");
        assertThat(Arrays.stream(unfolded.split("\r\n")).filter(l -> l.startsWith("DESCRIPTION:Ü")))
                .containsExactly("DESCRIPTION:" + description);
        assertThat(ics).doesNotContain("�");
    }
}
