
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SurgeDynamicClient {

    private final String apiKey;
    private final String baseUrl;
    private final String environment;
    private final HttpClient http = HttpClient.newHttpClient();

    public SurgeDynamicClient(String apiKey) {
        this(apiKey, "http://localhost:8087", "PRODUCTION");
    }

    public SurgeDynamicClient(String apiKey, String baseUrl, String environment) {
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.environment = environment;
    }

    public static class PriceQuote {
        private final String quoteId;
        private final double surgeMultiplier;
        private final double finalPrice;
        private final String rawJson;

        public PriceQuote(String quoteId, double surgeMultiplier, double finalPrice, String rawJson) {
            this.quoteId = quoteId;
            this.surgeMultiplier = surgeMultiplier;
            this.finalPrice = finalPrice;
            this.rawJson = rawJson;
        }
        public String getQuoteId() { return quoteId; }
        public double getSurgeMultiplier() { return surgeMultiplier; }
        public double getFinalPrice() { return finalPrice; }
        public String getRawJson() { return rawJson; }
    }

    public PriceQuote calculateQuote(String zoneCode, int demand, int supply, double distanceKm, double durationMin) throws Exception {
        String json = String.format(
            "{\"zoneCode\":\"%s\",\"activeDemand\":%d,\"availableSupply\":%d,\"distanceKm\":%.2f,\"durationMin\":%.2f}",
            zoneCode, demand, supply, distanceKm, durationMin
        );
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + "/api/v2/surge/quote"))
            .header("Content-Type", "application/json")
            .header("X-API-Key", apiKey)
            .header("X-Environment", environment)
            .POST(HttpRequest.BodyPublishers.ofString(json))
            .build();

        String body = http.send(req, HttpResponse.BodyHandlers.ofString()).body();
        String qId = extractString(body, "quoteId");
        double mult = extractDouble(body, "surgeMultiplier");
        double price = extractDouble(body, "finalPrice");
        return new PriceQuote(qId, mult, price, body);
    }

    private String extractString(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        return m.find() ? m.group(1) : "N/A";
    }

    private double extractDouble(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*([0-9.]+)").matcher(json);
        return m.find() ? Double.parseDouble(m.group(1)) : 0.0;
    }
}
