package com.upifraud.detector.service;

import com.upifraud.detector.dto.Dtos.NetworkDto;
import com.upifraud.detector.dto.Dtos.NetworkLink;
import com.upifraud.detector.dto.Dtos.NetworkNode;
import com.upifraud.detector.dto.Dtos.TransactionDto;
import com.upifraud.detector.repository.TransactionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class VpaService {

    private static final int MAX_EDGES = 150;

    private final JdbcTemplate jdbc;
    private final TransactionRepository transactions;
    private final AlertQueryService alerts;

    public VpaService(JdbcTemplate jdbc, TransactionRepository transactions, AlertQueryService alerts) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.alerts = alerts;
    }

    /** Sent and received transactions of a VPA, newest first. */
    public List<TransactionDto> history(String vpa, int limit) {
        List<Long> ids = jdbc.queryForList("""
                (SELECT id, txn_timestamp FROM transactions WHERE payer_vpa = ? ORDER BY txn_timestamp DESC LIMIT ?)
                UNION ALL
                (SELECT id, txn_timestamp FROM transactions WHERE payee_vpa = ? ORDER BY txn_timestamp DESC LIMIT ?)
                ORDER BY txn_timestamp DESC LIMIT ?""", vpa, limit, vpa, limit, limit)
                .stream().map(r -> ((Number) r.get("id")).longValue()).toList();
        // Two index-friendly queries combined (UNION ALL) instead of "payer = ? OR payee = ?".
        Map<Long, Object[]> alertByTxn = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            String in = String.join(",", ids.stream().map(x -> "?").toList());
            jdbc.query("SELECT transaction_id, id, status FROM alerts WHERE transaction_id IN (" + in + ")",
                    rs -> {
                        alertByTxn.put(rs.getLong(1), new Object[]{rs.getLong(2), rs.getString(3)});
                    }, ids.toArray());
        }
        Map<Long, Integer> order = new LinkedHashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            order.put(ids.get(i), i);
        }
        return transactions.findAllById(ids).stream()
                .sorted((a, b) -> Integer.compare(order.get(a.getId()), order.get(b.getId())))
                .map(t -> {
                    Object[] al = alertByTxn.get(t.getId());
                    return Mappers.txn(t, al == null ? null : (Long) al[0], al == null ? null : (String) al[1]);
                }).toList();
    }

    /**
     * One-hop money-flow graph around a VPA: who paid it (fan-in, the mule
     * signature) and whom it paid (cash-out). Edges are aggregated per
     * counterparty. PAY only: a COLLECT is a request, not money that moved.
     */
    public NetworkDto network(String vpa, int windowMinutes) {
        String agg = """
                SELECT %s AS other, count(*) AS n, sum(t.amount) AS total, max(t.risk_score) AS max_risk,
                       bool_or(a.id IS NOT NULL) AS flagged
                FROM transactions t LEFT JOIN alerts a ON a.transaction_id = t.id
                WHERE t.%s = ? AND t.txn_type = 'PAY' AND t.txn_timestamp > now() - make_interval(mins => ?)
                GROUP BY 1 ORDER BY max(t.risk_score) DESC, count(*) DESC LIMIT %d""";
        record Edge(String other, long n, BigDecimal total, int maxRisk, boolean flagged) {
        }
        List<Edge> incoming = jdbc.query(agg.formatted("t.payer_vpa", "payee_vpa", MAX_EDGES),
                (rs, i) -> new Edge(rs.getString(1), rs.getLong(2), rs.getBigDecimal(3), rs.getInt(4), rs.getBoolean(5)),
                vpa, windowMinutes);
        List<Edge> outgoing = jdbc.query(agg.formatted("t.payee_vpa", "payer_vpa", MAX_EDGES),
                (rs, i) -> new Edge(rs.getString(1), rs.getLong(2), rs.getBigDecimal(3), rs.getInt(4), rs.getBoolean(5)),
                vpa, windowMinutes);

        Map<String, NetworkNode> nodes = new LinkedHashMap<>();
        List<NetworkLink> links = new ArrayList<>();
        long centerCount = 0;
        BigDecimal centerTotal = BigDecimal.ZERO;
        int centerRisk = 0;
        boolean centerFlagged = false;
        for (Edge e : incoming) {
            nodes.putIfAbsent(e.other(), new NetworkNode(e.other(), "PAYER", e.n(), e.total(), e.maxRisk(), e.flagged()));
            links.add(new NetworkLink(e.other(), vpa, e.n(), e.total(), e.maxRisk(), e.flagged()));
            centerCount += e.n();
            centerTotal = centerTotal.add(e.total());
            centerRisk = Math.max(centerRisk, e.maxRisk());
            centerFlagged |= e.flagged();
        }
        for (Edge e : outgoing) {
            nodes.putIfAbsent(e.other(), new NetworkNode(e.other(), "PAYEE", e.n(), e.total(), e.maxRisk(), e.flagged()));
            links.add(new NetworkLink(vpa, e.other(), e.n(), e.total(), e.maxRisk(), e.flagged()));
            centerRisk = Math.max(centerRisk, e.maxRisk());
            centerFlagged |= e.flagged();
        }
        List<NetworkNode> all = new ArrayList<>();
        all.add(new NetworkNode(vpa, "CENTER", centerCount, centerTotal, centerRisk, centerFlagged));
        all.addAll(nodes.values());
        return new NetworkDto(vpa, windowMinutes, all, links);
    }
}
