package com.upifraud.detector.api;

import com.upifraud.detector.dto.Dtos.EvaluationReport;
import com.upifraud.detector.dto.Dtos.NetworkDto;
import com.upifraud.detector.dto.Dtos.OverviewStats;
import com.upifraud.detector.dto.Dtos.TransactionDto;
import com.upifraud.detector.service.EvaluationService;
import com.upifraud.detector.service.StatsService;
import com.upifraud.detector.service.VpaService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Validated
@RestController
@RequestMapping("/api")
public class StatsController {

    private final StatsService stats;
    private final VpaService vpas;
    private final EvaluationService evaluation;

    public StatsController(StatsService stats, VpaService vpas, EvaluationService evaluation) {
        this.stats = stats;
        this.vpas = vpas;
        this.evaluation = evaluation;
    }

    @GetMapping("/stats/overview")
    public OverviewStats overview(@RequestParam(defaultValue = "60") @Min(1) @Max(1440) int windowMinutes) {
        return stats.overview(windowMinutes);
    }

    @GetMapping("/vpa/{vpa}/history")
    public List<TransactionDto> history(@PathVariable String vpa, @RequestParam(defaultValue = "50") @Min(1) @Max(500) int limit) {
        return vpas.history(vpa, limit);
    }

    @GetMapping("/vpa/{vpa}/network")
    public NetworkDto network(@PathVariable String vpa,
                              @RequestParam(defaultValue = "1440") @Min(1) @Max(10080) int windowMinutes) {
        return vpas.network(vpa, windowMinutes);
    }

    /** windowMinutes omitted = all data. */
    @GetMapping("/evaluation")
    public EvaluationReport evaluation(@RequestParam(required = false) @Min(1) @Max(10080) Integer windowMinutes) {
        return evaluation.evaluate(windowMinutes);
    }
}
