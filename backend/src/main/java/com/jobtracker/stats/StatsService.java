package com.jobtracker.stats;

import com.jobtracker.application.ApplicationService;
import com.jobtracker.application.ApplicationStatus;
import com.jobtracker.application.Source;
import com.jobtracker.stats.StatsDtos.Overview;
import com.jobtracker.stats.StatsDtos.SourceStat;
import com.jobtracker.stats.StatsDtos.Stats;
import com.jobtracker.stats.StatsDtos.WeekStat;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Funnel statistics computed in SQL from the status history, so an application that went
 * Applied → Interview → Rejected still counts as "interviewed" even though it now sits in Rejected.
 */
@Service
public class StatsService {

    /** Per application: did it ever reach each stage, and when did it first get an answer? */
    private static final String JOURNEY = """
            WITH journey AS (
                SELECT a.id, a.source, a.status, a.applied_on, a.status_changed_at,
                       a.status <> 'SAVED' OR a.applied_on IS NOT NULL AS applied,
                       bool_or(h.to_status IN ('INTERVIEW', 'OFFER')) AS interviewed,
                       bool_or(h.to_status = 'OFFER') AS offered,
                       bool_or(h.to_status IN ('INTERVIEW', 'OFFER', 'REJECTED')) AS responded,
                       min(h.changed_at) FILTER (WHERE h.to_status IN ('INTERVIEW', 'OFFER', 'REJECTED'))
                           AS first_response_at,
                       min(h.changed_at) FILTER (WHERE h.to_status = 'APPLIED') AS applied_at
                FROM applications a
                LEFT JOIN status_changes h ON h.application_id = a.id
                WHERE a.owner_id = :owner
                GROUP BY a.id
            )
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public StatsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Stats stats(Long ownerId) {
        MapSqlParameterSource params = new MapSqlParameterSource("owner", ownerId)
                .addValue("staleDays", (int) ApplicationService.STALE_AFTER.toDays());
        return new Stats(overview(params), bySource(params), weekly(params));
    }

    private Overview overview(MapSqlParameterSource params) {
        Map<ApplicationStatus, Long> byStatus = new EnumMap<>(ApplicationStatus.class);
        for (ApplicationStatus s : ApplicationStatus.values()) {
            byStatus.put(s, 0L);
        }
        jdbc.query("SELECT status, count(*) FROM applications WHERE owner_id = :owner GROUP BY status", params,
                rs -> {
                    byStatus.put(ApplicationStatus.valueOf(rs.getString(1)), rs.getLong(2));
                });
        return jdbc.queryForObject(JOURNEY + """
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE applied) AS applied,
                       count(*) FILTER (WHERE applied AND responded) AS responded,
                       count(*) FILTER (WHERE applied AND interviewed) AS interviewed,
                       count(*) FILTER (WHERE offered) AS offers,
                       percentile_cont(0.5) WITHIN GROUP (ORDER BY
                           extract(epoch FROM first_response_at - coalesce(applied_at, applied_on::timestamptz)) / 86400)
                           FILTER (WHERE first_response_at IS NOT NULL
                                   AND coalesce(applied_at, applied_on::timestamptz) IS NOT NULL
                                   AND first_response_at >= coalesce(applied_at, applied_on::timestamptz))
                           AS median_days,
                       count(*) FILTER (WHERE status = 'APPLIED') AS awaiting,
                       count(*) FILTER (WHERE status = 'APPLIED'
                                        AND status_changed_at < now() - make_interval(days => CAST(:staleDays AS int))) AS stale,
                       count(*) FILTER (WHERE applied_on > current_date - 7) AS this_week,
                       count(*) FILTER (WHERE applied_on > current_date - 14 AND applied_on <= current_date - 7) AS last_week,
                       (SELECT count(*) FROM interviews WHERE owner_id = :owner AND starts_at > now()
                            AND outcome = 'PENDING') AS upcoming,
                       (SELECT count(*) FROM reminders WHERE owner_id = :owner AND NOT done AND due_at < now()) AS overdue
                FROM journey
                """, params, (rs, i) -> {
                    long applied = rs.getLong("applied");
                    long responded = rs.getLong("responded");
                    long interviewed = rs.getLong("interviewed");
                    long offers = rs.getLong("offers");
                    double median = rs.getDouble("median_days");
                    Double medianDays = rs.wasNull() ? null : Math.round(median * 10) / 10.0;
                    return new Overview(byStatus, rs.getLong("total"), applied, responded, interviewed, offers,
                            ratio(responded, applied), ratio(interviewed, applied), ratio(offers, applied), medianDays,
                            rs.getLong("awaiting"), rs.getLong("stale"), rs.getLong("upcoming"), rs.getLong("overdue"),
                            rs.getLong("this_week"), rs.getLong("last_week"));
                });
    }

    private List<SourceStat> bySource(MapSqlParameterSource params) {
        return jdbc.query(JOURNEY + """
                SELECT source,
                       count(*) FILTER (WHERE applied) AS applied,
                       count(*) FILTER (WHERE applied AND interviewed) AS interviewed,
                       count(*) FILTER (WHERE offered) AS offers
                FROM journey
                GROUP BY source
                HAVING count(*) FILTER (WHERE applied) > 0
                ORDER BY applied DESC, source
                """, params, (rs, i) -> {
                    long applied = rs.getLong("applied");
                    long interviewed = rs.getLong("interviewed");
                    return new SourceStat(Source.valueOf(rs.getString("source")), applied, interviewed,
                            rs.getLong("offers"), ratio(interviewed, applied));
                });
    }

    /** Last 12 ISO weeks including empty ones (generate_series), so the chart has no gaps. */
    private List<WeekStat> weekly(MapSqlParameterSource params) {
        return jdbc.query("""
                WITH weeks AS (
                    SELECT generate_series(date_trunc('week', current_date) - interval '11 weeks',
                                           date_trunc('week', current_date), interval '1 week')::date AS week_start
                )
                SELECT w.week_start,
                       (SELECT count(*) FROM applications a WHERE a.owner_id = :owner
                            AND a.applied_on >= w.week_start AND a.applied_on < w.week_start + 7) AS applied,
                       (SELECT count(*) FROM interviews i WHERE i.owner_id = :owner AND i.outcome <> 'CANCELLED'
                            AND i.starts_at >= w.week_start AND i.starts_at < w.week_start + 7) AS interviews
                FROM weeks w
                ORDER BY w.week_start
                """, params, (rs, i) -> new WeekStat(rs.getDate("week_start").toLocalDate(), rs.getLong("applied"),
                rs.getLong("interviews")));
    }

    static Double ratio(long part, long whole) {
        return whole == 0 ? null : (double) part / whole;
    }
}
