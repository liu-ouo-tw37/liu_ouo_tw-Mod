package tw.liuouo.examreview;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class WeatherService {
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final Gson GSON = new Gson();

    public static class ForecastData {
        public String dateTime;
        public double temp;
        public String description;

        public ForecastData(String dateTime, double temp, String description) {
            this.dateTime = dateTime;
            this.temp = temp;
            this.description = description;
        }
    }

    public static class WeatherResult {
        public String cityName;
        public double currentTemp;
        public int currentHumidity;
        public String currentDescription;
        public List<ForecastData> forecasts = new ArrayList<>();
    }

    public static CompletableFuture<WeatherResult> fetchWeather(String cityName) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String apiKey = ModConfig.get().weatherApiKey;

                if (apiKey == null || apiKey.isBlank()) {
                    throw new IllegalStateException("請先至遊戲主畫面「模組 -> 設定」中填寫 OpenWeather API Key！");
                }

                String encodedCity = URLEncoder.encode(cityName, StandardCharsets.UTF_8);
                String geoUrl = String.format("https://api.openweathermap.org/geo/1.0/direct?q=%s&limit=1&lang=zh_tw&appid=%s", encodedCity, apiKey);

                HttpRequest geoRequest = HttpRequest.newBuilder().uri(URI.create(geoUrl)).GET().build();
                String geoResponse = CLIENT.send(geoRequest, HttpResponse.BodyHandlers.ofString()).body();

                JsonArray geoArray = GSON.fromJson(geoResponse, JsonArray.class);
                if (geoArray == null || geoArray.isEmpty()) {
                    throw new IllegalArgumentException("找不到該城市，請檢查名稱是否輸入正確（支援中文，如：台北、板橋）。");
                }

                JsonObject location = geoArray.get(0).getAsJsonObject();
                double lat = location.get("lat").getAsDouble();
                double lon = location.get("lon").getAsDouble();

                String resolvedName = location.get("name").getAsString();
                if (location.has("local_names") && location.getAsJsonObject("local_names").has("zh")) {
                    resolvedName = location.getAsJsonObject("local_names").get("zh").getAsString();
                }

                String weatherUrl = String.format("https://api.openweathermap.org/data/2.5/forecast?lat=%f&lon=%f&units=metric&lang=zh_tw&appid=%s", lat, lon, apiKey);

                HttpRequest weatherRequest = HttpRequest.newBuilder().uri(URI.create(weatherUrl)).GET().build();
                String weatherResponse = CLIENT.send(weatherRequest, HttpResponse.BodyHandlers.ofString()).body();

                JsonObject weatherJson = GSON.fromJson(weatherResponse, JsonObject.class);

                WeatherResult result = new WeatherResult();
                result.cityName = resolvedName;

                JsonArray list = weatherJson.getAsJsonArray("list");
                if (list != null && !list.isEmpty()) {
                    JsonObject current = list.get(0).getAsJsonObject();
                    result.currentTemp = current.getAsJsonObject("main").get("temp").getAsDouble();
                    result.currentHumidity = current.getAsJsonObject("main").get("humidity").getAsInt();
                    result.currentDescription = current.getAsJsonArray("weather").get(0).getAsJsonObject().get("description").getAsString();

                    for (int i = 8; i < list.size(); i += 8) {
                        JsonObject forecastItem = list.get(i).getAsJsonObject();
                        String dtStr = forecastItem.get("dt_txt").getAsString();
                        String dateOnly = dtStr.substring(5, 16);
                        double fTemp = forecastItem.getAsJsonObject("main").get("temp").getAsDouble();
                        String fDesc = forecastItem.getAsJsonArray("weather").get(0).getAsJsonObject().get("description").getAsString();

                        result.forecasts.add(new ForecastData(dateOnly, fTemp, fDesc));
                    }
                }

                return result;
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage(), e);
            }
        });
    }
}