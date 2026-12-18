package com.upifraud.detector.service;

import com.upifraud.detector.dto.Dtos.AnalystMetric;
import com.upifraud.detector.dto.Dtos.Confusion;
import com.upifraud.detector.dto.Dtos.EvaluationReport;
import com.upifraud.detector.dto.Dtos.RuleMetric;
import com.upifraud.detector.dto.Dtos.ScenarioMetric;
import com.upifraud.detector.rules.RuleEngine;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Offline-style evaluation against the simulator's ground truth
 * (simulated_label). This is the ONLY code that reads that column.
 *
 *  * overall:   actual = labelled as fraud; predicted = an alert was raised
 *  * per rule:  precision = share of the rule's firings that hit ANY labelled
 *               fraud; recall = share of ITS OWN scenario's txns it fired on
 *  * per scenario: share of each scenario's txns that ended up as alerts
 *  * analyst:   precision as judged by humans: FRAUD / (FRAUD + SAFE)
 *
 * Caveat: some labelled txns are undetectable by design, e.g. the first 8
 * payments into a mule (the rule needs > 8 distinct payers) or the first two
 * structured payments. So recall < 100% is expected and realistic.
 */
@Service
@Transactional(readOnly = true)
public class EvaluationService {

    private final JdbcTemplate jdbc;
    private final RuleEngine engine;

    public EvaluationService(JdbcTemplate jdbc, RuleEngine engine) {
        this.jdbc = jdbc;
        this.engine = engine;
    }

    public EvaluationReport evaluate(Integer windowMinutes) {
        // Safe to inline: windowMinutes is a validated Integer, never user text.
        String where = windowMinutes == null ? "TRUE" : "t.created_at > now() - make_interval(mins => " + windowMinutes + ")";

        Map<String, Object> o = jdbc.queryForMap("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE t.simulated_label IS NOT NULL) AS labelled,
                       count(*) FILTER (WHERE t.simulated_label IS NOT NULL AND a.id IS NOT NULL) AS tp,
                       count(*) FILTER (WHERE t.simulated_label IS NULL AND a.id IS NOT NULL) AS fp,
                       count(*) FILTER (WHERE t.simulated_label IS NOT NULL AND a.id IS NULL) AS fn,
                       count(*) FILTER (WHERE t.simulated_label IS NULL AND a.id IS NULL) AS tn,
                       count(*) FILTER (WHERE NOT t.ml_available) AS no_ml
                FROM transactions t LEFT JOIN alerts a ON a.transaction_id = t.id
                WHERE\s""" + where);
        long total = n(o.get("total"));
        Confusion overall = confusion(n(o.get("tp")), n(o.get("fp")), n(o.get("fn")), n(o.get("tn")));

        List<String> codes = new ArrayList<>(engine.ruleCodes());
        codes.add("ML_ANOMALY");
        String values = String.join(",", codes.stream().map(c -> "('" + c.replace("'", "") + "')").toList());
        List<RuleMetric> perRule = jdbc.query("""
                SELECT r.code,
                       count(*) FILTER (WHERE t.triggered_rules @> ARRAY[r.code]) AS fired,
                       count(*) FILTER (WHERE t.triggered_rules @> ARRAY[r.code] AND t.simulated_label IS NOT NULL) AS fired_fraud,
                       count(*) FILTER (WHERE t.simulated_label = r.code) AS scenario,
                       count(*) FILTER (WHERE t.simulated_label = r.code AND t.triggered_rules @> ARRAY[r.code]) AS caught
                FROM transactions t CROSS JOIN (VALUES %s) AS r(code)
                WHERE %s GROUP BY r.code ORDER BY r.code""".formatted(values, where),
                (rs, i) -> {
                    long fired = rs.getLong("fired");
                    long firedFraud = rs.getLong("fired_fraud");
                    long scenario = rs.getLong("scenario");
                    long caught = rs.getLong("caught");
                    double p = ratio(firedFraud, fired);
                    double r = ratio(caught, scenario);
                    return new RuleMetric(rs.getString("code"), fired, firedFraud, scenario, caught, p, r, f1(p, r));
                });

        List<ScenarioMetric> perScenario = jdbc.query("""
                SELECT t.simulated_label, count(*), count(a.id) FROM transactions t
                LEFT JOIN alerts a ON a.transaction_id = t.id
                WHERE t.simulated_label IS NOT NULL AND %s GROUP BY 1 ORDER BY 1""".formatted(where),
                (rs, i) -> new ScenarioMetric(rs.getString(1), rs.getLong(2), rs.getLong(3), ratio(rs.getLong(3), rs.getLong(2))));

        Map<String, Object> an = jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE status = 'FRAUD') AS fraud, count(*) FILTER (WHERE status = 'SAFE') AS safe,
                       count(*) FILTER (WHERE status = 'ESCALATED') AS escalated, count(*) FILTER (WHERE status = 'OPEN') AS open
                FROM alerts a JOIN transactions t ON t.id = a.transaction_id WHERE\s""" + where);
        long fraud = n(an.get("fraud"));
        long safe = n(an.get("safe"));
        AnalystMetric analyst = new AnalystMetric(fraud, safe, n(an.get("escalated")), n(an.get("open")), ratio(fraud, fraud + safe));

        return new EvaluationReport(windowMinutes, total, n(o.get("labelled")), overall, perRule, perScenario, analyst,
                ratio(n(o.get("no_ml")), total),
                "Ground truth = simulatedLabel (simulator only). Rule recall counts only the rule's own scenario.");
    }

    static Confusion confusion(long tp, long fp, long fn, long tn) {
        double p = ratio(tp, tp + fp);
        double r = ratio(tp, tp + fn);
        return new Confusion(tp, fp, fn, tn, p, r, f1(p, r), ratio(fp, fp + tn));
    }

    static double ratio(long a, long b) {
        return b == 0 ? 0 : Math.round(a * 10_000.0 / b) / 10_000.0;
    }

    static double f1(double p, double r) {
        return p + r == 0 ? 0 : Math.round(2 * p * r / (p + r) * 10_000.0) / 10_000.0;
    }

    private static long n(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }
}
