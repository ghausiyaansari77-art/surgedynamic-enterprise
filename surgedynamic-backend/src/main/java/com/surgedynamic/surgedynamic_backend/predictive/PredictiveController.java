package com.surgedynamic.surgedynamic_backend.predictive;

import com.surgedynamic.surgedynamic_backend.model.HistoricalDemandRecord;
import com.surgedynamic.surgedynamic_backend.model.PricingRecommendation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/predictive")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class PredictiveController {

    private final PredictiveMarketService predictiveService;

    @GetMapping("/forecast")
    public Map<String, Object> getForecast(
            @RequestParam(defaultValue = "INDORE_CENTRAL") String zoneCode,
            @RequestParam(defaultValue = "110") int currentDemand,
            @RequestParam(defaultValue = "35") int currentSupply,
            @RequestParam(defaultValue = "CLEAR") String weather) {
        return predictiveService.getMarketForecast(zoneCode, currentDemand, currentSupply, weather);
    }

    @PostMapping("/observe")
    public HistoricalDemandRecord recordActual(@RequestBody Map<String, Object> req) {
        return predictiveService.recordObservedSample(
            String.valueOf(req.getOrDefault("zoneCode", "INDORE_CENTRAL")),
            Integer.parseInt(String.valueOf(req.getOrDefault("predictedDemand", 120))),
            Integer.parseInt(String.valueOf(req.getOrDefault("actualDemand", 125))),
            Integer.parseInt(String.valueOf(req.getOrDefault("actualSupply", 35)))
        );
    }

    @GetMapping("/recommendations")
    public List<PricingRecommendation> listRecommendations(@RequestParam(defaultValue = "INDORE_CENTRAL") String zoneCode) {
        return predictiveService.getRecommendations(zoneCode);
    }

    @PostMapping("/recommendations/generate")
    public PricingRecommendation generateRec(@RequestBody Map<String, Object> req) {
        return predictiveService.generateRecommendation(
            String.valueOf(req.getOrDefault("zoneCode", "INDORE_CENTRAL")),
            String.valueOf(req.getOrDefault("tenantOrg", "QuickRide Mobility")),
            Integer.parseInt(String.valueOf(req.getOrDefault("observedDemand", 180))),
            Integer.parseInt(String.valueOf(req.getOrDefault("observedSupply", 30)))
        );
    }

    @PostMapping("/recommendations/{recId}/review")
    public PricingRecommendation reviewRec(@PathVariable String recId, @RequestBody Map<String, Object> req) {
        boolean approve = Boolean.parseBoolean(String.valueOf(req.getOrDefault("approve", false)));
        String reviewer = String.valueOf(req.getOrDefault("reviewer", "owner@quickride.io"));
        return predictiveService.reviewRecommendation(recId, approve, reviewer);
    }
}