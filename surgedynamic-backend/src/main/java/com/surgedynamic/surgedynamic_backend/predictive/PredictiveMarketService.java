package com.surgedynamic.surgedynamic_backend.predictive;

import com.surgedynamic.surgedynamic_backend.model.*;
import com.surgedynamic.surgedynamic_backend.repository.*;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PredictiveMarketService {

    private final HistoricalDemandRecordRepository histRepo;
    private final PricingRecommendationRepository recRepo;
    private final EventSurgePolicyRepository eventRepo;
    private final PricingZoneRuleRepository ruleRepo;

    @PostConstruct
    public void seedHistoricalAndRecommendations() {
        if (histRepo.count() == 0) {
            List<String> zones = List.of("AIRPORT_ZONE", "INDORE_CENTRAL", "INDORE_AIRPORT", "MUMBAI_BKC", "MANHATTAN_BUSINESS");
            int[][] samples = {
                {9, 105, 110, 42, 40, 145},
                {13, 82, 85, 50, 48, 118},
                {18, 138, 145, 32, 30, 195},
                {20, 152, 160, 28, 27, 225},
                {22, 95, 92, 45, 46, 130}
            };
            List<HistoricalDemandRecord> batch = new ArrayList<>();
            for (String z : zones) {
                for (int i = 0; i < samples.length; i++) {
                    int[] s = samples[i];
                    batch.add(HistoricalDemandRecord.builder()
                        .zoneCode(z)
                        .dayType(i % 2 == 0 ? "WEEKDAY" : "WEEKEND")
                        .seasonTag(i == 3 ? "FESTIVE_PEAK" : "REGULAR")
                        .hourOfDay(s[0])
                        .predictedDemand(s[1]).actualDemand(s[2])
                        .predictedSupply(s[3]).actualSupply(s[4])
                        .realizedSurge(s[5] / 100.0)
                        .dataSource("SYNTHETIC_HISTORICAL_BASELINE")
                        .recordedAt(Instant.now().minus(samples.length - i, ChronoUnit.DAYS))
                        .build());
                }
            }
            histRepo.saveAll(batch);
        }

        if (recRepo.count() == 0) {
            recRepo.save(PricingRecommendation.builder()
                .recommendationId("REC-INDORE-01").tenantOrg("QuickRide Mobility").zoneCode("INDORE_CENTRAL")
                .title("Evening Peak Surge Cap & Base Adjustment")
                .rationale("Historical 18:00-21:00 demand exceeds supply by 4.1x on weekdays; raising max cap prevents driver churn.")
                .currentMaxCap(2.5).recommendedMaxCap(2.85)
                .currentBaseFare(50.0).recommendedBaseFare(55.0)
                .status("PENDING_APPROVAL").createdAt(Instant.now()).build());
        }
    }

    // F51 - F59: Complete Predictive Intelligence Snapshot
    public Map<String, Object> getMarketForecast(String zoneCode, int currentDemand, int currentSupply, String weatherForecast) {
        String zc = zoneCode.toUpperCase();
        List<HistoricalDemandRecord> history = histRepo.findByZoneCodeIgnoreCaseOrderByRecordedAtDesc(zc);
        if (history.isEmpty()) {
            history = histRepo.findByZoneCodeIgnoreCaseOrderByRecordedAtDesc("AIRPORT_ZONE");
        }

        // F51 & F54: Historical Mean, StdDev & Z-Score Anomaly Detection
        double meanDemand = history.stream().mapToInt(HistoricalDemandRecord::getActualDemand).average().orElse(95.0);
        double variance = history.stream().mapToDouble(r -> Math.pow(r.getActualDemand() - meanDemand, 2)).average().orElse(400.0);
        double stdDev = Math.max(10.0, Math.sqrt(variance));
        double zScore = Math.round(((currentDemand - meanDemand) / stdDev) * 100.0) / 100.0;
        boolean isAnomaly = zScore >= 2.2;

        // F56 & F57: Weather & Scheduled Event Multipliers
        String weather = (weatherForecast == null || weatherForecast.isBlank()) ? "CLEAR" : weatherForecast.toUpperCase();
        double weatherImpact = switch (weather) {
            case "STORM" -> 1.35;
            case "HEAVY_RAIN" -> 1.22;
            case "LIGHT_RAIN" -> 1.12;
            default -> 1.00;
        };

        double eventBoost = eventRepo.findAll().stream()
            .filter(e -> e.isActive() && e.getZoneCode().equalsIgnoreCase(zc))
            .mapToDouble(EventSurgePolicy::getBoostMultiplier)
            .max().orElse(0.0);

        // F52 & F53: 15m, 30m, 60m Demand & Supply Forecasts (Weighted Exponential Trend)
        double blendedBase = (0.65 * currentDemand) + (0.35 * meanDemand);
        int pred15m = (int) Math.round(blendedBase * 1.12 * weatherImpact + (eventBoost * 20));
        int pred30m = (int) Math.round(blendedBase * 1.24 * weatherImpact + (eventBoost * 35));
        int pred60m = (int) Math.round(blendedBase * 1.15 * weatherImpact + (eventBoost * 25));

        int sup15m = Math.max(5, (int) Math.round(currentSupply * (weather.contains("RAIN") ? 0.88 : 0.96)));
        int sup30m = Math.max(5, (int) Math.round(currentSupply * (weather.contains("RAIN") ? 0.82 : 0.92)));
        int sup60m = Math.max(5, (int) Math.round(currentSupply * 1.05));

        // F55: Predictive Surge Range
        double surge15 = estimateSurge(pred15m, sup15m, eventBoost);
        double surge30 = estimateSurge(pred30m, sup30m, eventBoost);
        double minPredSurge = Math.min(surge15, surge30);
        double maxPredSurge = Math.max(surge15, surge30);

        // F59: Forecast Accuracy Monitoring (MAE & RMSE)
        double mae = history.stream()
            .mapToDouble(r -> Math.abs(r.getPredictedDemand() - r.getActualDemand()))
            .average().orElse(4.2);
        double rmse = Math.sqrt(history.stream()
            .mapToDouble(r -> Math.pow(r.getPredictedDemand() - r.getActualDemand(), 2))
            .average().orElse(22.0));
        double accuracyPct = Math.max(0.0, Math.min(99.9, 100.0 - ((mae / Math.max(1.0, meanDemand)) * 100.0)));

        // F58: Seasonal & Weekly Pattern Breakdown
        Map<String, Object> seasonal = Map.of(
            "weekdayPeakMultiplier", 1.28,
            "weekendEveningMultiplier", 1.35,
            "festiveSeasonalLift", "+22%",
            "dominantTrend", isAnomaly ? "UNUSUAL_SPIKE_DETECTED" : "EVENING_COMMUTE_RAMP"
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("zoneCode", zc);
        res.put("dataSourceLabel", "SYNTHETIC_HISTORICAL_BASELINE + LIVE_OBSERVED");
        res.put("currentDemand", currentDemand);
        res.put("currentSupply", currentSupply);
        res.put("historicalMeanDemand", Math.round(meanDemand * 10.0) / 10.0);
        res.put("demandForecast", Map.of("next15Min", pred15m, "next30Min", pred30m, "next60Min", pred60m));
        res.put("supplyForecast", Map.of("next15Min", sup15m, "next30Min", sup30m, "next60Min", sup60m));
        res.put("anomalyAlert", Map.of(
            "detected", isAnomaly,
            "severity", zScore >= 3.5 ? "CRITICAL_SPIKE" : isAnomaly ? "ELEVATED_ANOMALY" : "NORMAL",
            "zScore", zScore,
            "message", isAnomaly
                ? "Unusual demand surge (" + currentDemand + " vs baseline " + Math.round(meanDemand) + ")"
                : "Demand within expected statistical band"
        ));
        res.put("predictiveSurgeRange", Map.of(
            "minExpectedSurge", minPredSurge,
            "maxExpectedSurge", maxPredSurge,
            "weatherCondition", weather,
            "activeEventBoost", eventBoost
        ));
        res.put("seasonalPatterns", seasonal);
        res.put("forecastAccuracy", Map.of(
            "mae", Math.round(mae * 100.0) / 100.0,
            "rmse", Math.round(rmse * 100.0) / 100.0,
            "accuracyPercent", Math.round(accuracyPct * 10.0) / 10.0,
            "sampleSize", history.size()
        ));
        res.put("historicalSeries", history);
        return res;
    }

    private double estimateSurge(int demand, int supply, double eventBoost) {
        double ratio = (double) demand / Math.max(1, supply);
        double raw = 1.0 + Math.max(0.0, (1.8 / (1.0 + Math.exp(-1.1 * (ratio - 2.2)))) - 0.3) + eventBoost;
        return Math.round(Math.min(raw, 3.5) * 100.0) / 100.0;
    }

    // F59: Record Observed Actual Demand vs Predicted to Update MAE/RMSE Live
    public HistoricalDemandRecord recordObservedSample(String zoneCode, int predictedDemand, int actualDemand, int actualSupply) {
        HistoricalDemandRecord rec = HistoricalDemandRecord.builder()
            .zoneCode(zoneCode.toUpperCase())
            .dayType("WEEKDAY").seasonTag("LIVE_WINDOW")
            .hourOfDay(LocalDateTime.now().getHour())
            .predictedDemand(predictedDemand).actualDemand(actualDemand)
            .predictedSupply(Math.max(10, actualSupply + 3)).actualSupply(actualSupply)
            .realizedSurge(estimateSurge(actualDemand, actualSupply, 0.0))
            .dataSource("LIVE_OBSERVED")
            .recordedAt(Instant.now()).build();
        return histRepo.save(rec);
    }

    // F60: Generate & Approve/Reject Tenant Pricing Recommendations (Human-in-the-Loop)
    public List<PricingRecommendation> getRecommendations(String zoneCode) {
        return recRepo.findByZoneCodeIgnoreCaseOrderByCreatedAtDesc(zoneCode.toUpperCase());
    }

    public PricingRecommendation generateRecommendation(String zoneCode, String tenantOrg, int observedDemand, int observedSupply) {
        String zc = zoneCode.toUpperCase();
        PricingZoneRule rule = ruleRepo.findByZoneCodeIgnoreCase(zc).orElse(null);
        double curCap = rule != null ? rule.getMaxSurgeCap() : 2.5;
        double curBase = rule != null ? rule.getBaseFare() : 50.0;
        double ratio = (double) observedDemand / Math.max(1, observedSupply);

        double recCap = ratio > 3.0 ? Math.min(4.0, Math.round((curCap + 0.35) * 100.0) / 100.0)
            : Math.max(1.5, Math.round((curCap - 0.15) * 100.0) / 100.0);
        double recBase = ratio > 3.0 ? Math.round((curBase * 1.10) * 10.0) / 10.0 : curBase;

        return recRepo.save(PricingRecommendation.builder()
            .recommendationId("REC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
            .tenantOrg(tenantOrg == null || tenantOrg.isBlank() ? "QuickRide Mobility" : tenantOrg)
            .zoneCode(zc)
            .title(ratio > 3.0 ? "High-Ratio Surge Cap Expansion" : "Off-Peak Cap Relaxation")
            .rationale("Observed D/S ratio " + (Math.round(ratio * 100.0) / 100.0) + "x warrants policy adjustment (requires tenant approval).")
            .currentMaxCap(curCap).recommendedMaxCap(recCap)
            .currentBaseFare(curBase).recommendedBaseFare(recBase)
            .status("PENDING_APPROVAL").createdAt(Instant.now()).build());
    }

    public PricingRecommendation reviewRecommendation(String recId, boolean approve, String reviewerEmail) {
        PricingRecommendation rec = recRepo.findByRecommendationId(recId)
            .orElseThrow(() -> new IllegalArgumentException("Recommendation not found: " + recId));
        if (!"PENDING_APPROVAL".equals(rec.getStatus())) {
            throw new IllegalStateException("Recommendation already reviewed: " + rec.getStatus());
        }
        rec.setStatus(approve ? "APPROVED" : "REJECTED");
        rec.setReviewedBy(reviewerEmail == null || reviewerEmail.isBlank() ? "owner@quickride.io" : reviewerEmail);
        rec.setReviewedAt(Instant.now());

        // Only apply to production PricingZoneRule if explicitly APPROVED by tenant
        if (approve) {
            ruleRepo.findByZoneCodeIgnoreCase(rec.getZoneCode()).ifPresent(rule -> {
                rule.setMaxSurgeCap(rec.getRecommendedMaxCap());
                rule.setBaseFare(rec.getRecommendedBaseFare());
                rule.setUpdatedAt(LocalDateTime.now());
                ruleRepo.save(rule);
            });
        }
        return recRepo.save(rec);
    }
}
