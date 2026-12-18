package com.upifraud.detector.service;

import com.upifraud.detector.dto.Dtos.CityItem;
import com.upifraud.detector.dto.Dtos.CountItem;
import com.upifraud.detector.dto.Dtos.OverviewStats;
import com.upifraud.detector.dto.Dtos.PayeeItem;
import com.upifraud.detector.dto.Dtos.TimePoint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Overview dashboard aggregates, in plain SQL. Each query is a range scan on
 * a created_at index. At very high volume these would move to pre-aggregated
 * per-minute rollups (or Prometheus), but direct SQL keeps the demo simple
 * and exact.
 */
@Service
@Transactional(readOnly = true)
public class StatsService {

    private final JdbcTemplate jdbc;

    public StatsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public OverviewStats overview(int windowMinutes) {
        String since = "now() - make_interval(mins => ?)";
        long lastMinuteTxns = jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE created_at > now() - interval '60 seconds'", Long.class);
        long last10mAlerts = jdbc.queryForObject(
                "SELECT count(*) FROM alerts WHERE created_at > now() - interval '10 minutes'", Long.class);
        long txns = jdbc.queryForObject("SELECT count(*) FROM transactions WHERE created_at > " + since, Long.class, windowMinutes);
        long alerts = jdbc.queryForObject("SELECT count(*) FROM alerts WHERE created_at > " + since, Long.class, windowMinutes);
        long open = jdbc.queryForObject("SELECT count(*) FROM alerts WHERE status = 'OPEN'", Long.class);
        Double ml = jdbc.queryForObject(
                "SELECT avg(CASE WHEN ml_available THEN 1.0 ELSE 0.0 END) FROM transactions WHERE created_at > now() - interval '5 minutes'",
                Double.class);

        List<CountItem> risk = jdbc.query(
                "SELECT risk_level, count(*) FROM transactions WHERE created_at > " + since + " GROUP BY risk_level",
                (rs, i) -> new CountItem(rs.getString(1), rs.getLong(2)), windowMinutes);

        List<CountItem> rules = jdbc.query("""
                SELECT r.rule_code, count(*) FROM alert_reasons r JOIN alerts a ON a.id = r.alert_id
                WHERE a.created_at > %s GROUP BY r.rule_code ORDER BY count(*) DESC LIMIT 10""".formatted(since),
                (rs, i) -> new CountItem(rs.getString(1), rs.getLong(2)), windowMinutes);

        // Mule candidates: payees with alerted money (PAY, not COLLECT requests) from many DISTINCT payers.
        List<PayeeItem> payees = jdbc.query("""
                SELECT a.payee_vpa, count(*), count(DISTINCT a.payer_vpa), sum(a.amount)
                FROM alerts a JOIN transactions t ON t.id = a.transaction_id
                WHERE a.created_at > %s AND t.txn_type = 'PAY' GROUP BY a.payee_vpa
                HAVING count(DISTINCT a.payer_vpa) > 1
                ORDER BY count(DISTINCT a.payer_vpa) DESC, count(*) DESC LIMIT 10""".formatted(since),
                (rs, i) -> new PayeeItem(rs.getString(1), rs.getLong(2), rs.getLong(3), rs.getBigDecimal(4)), windowMinutes);

        List<CityItem> cities = jdbc.query("""
                SELECT coalesce(t.city, 'Unknown'), count(*), count(*) FILTER (WHERE a.status = 'FRAUD')
                FROM alerts a JOIN transactions t ON t.id = a.transaction_id
                WHERE a.created_at > %s GROUP BY 1 ORDER BY 2 DESC LIMIT 12""".formatted(since),
                (rs, i) -> new CityItem(rs.getString(1), rs.getLong(2), rs.getLong(3)), windowMinutes);

        // Per-minute series for the last 30 minutes (or the window, if shorter).
        int seriesMinutes = Math.min(windowMinutes, 30);
        List<TimePoint> timeline = jdbc.query("""
                WITH m AS (SELECT generate_series(date_trunc('minute', now()) - make_interval(mins => ? - 1),
                                                  date_trunc('minute', now()), interval '1 minute') AS minute),
                     t AS (SELECT date_trunc('minute', created_at) AS minute, count(*) AS n FROM transactions
                           WHERE created_at >= date_trunc('minute', now()) - make_interval(mins => ? - 1) GROUP BY 1),
                     a AS (SELECT date_trunc('minute', created_at) AS minute, count(*) AS n FROM alerts
                           WHERE created_at >= date_trunc('minute', now()) - make_interval(mins => ? - 1) GROUP BY 1)
                SELECT m.minute, coalesce(t.n, 0), coalesce(a.n, 0) FROM m
                LEFT JOIN t ON t.minute = m.minute LEFT JOIN a ON a.minute = m.minute ORDER BY m.minute""",
                (rs, i) -> new TimePoint(rs.getTimestamp(1).toInstant(), rs.getLong(2), rs.getLong(3)),
                seriesMinutes, seriesMinutes, seriesMinutes);

        return new OverviewStats(windowMinutes, lastMinuteTxns / 60.0, last10mAlerts / 10.0, txns, alerts, open,
                ml == null ? 1.0 : ml, risk, rules, payees, cities, timeline);
    }
}
