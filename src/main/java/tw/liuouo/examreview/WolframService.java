package tw.liuouo.examreview;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

public class WolframService {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public static CompletableFuture<String> evaluate(String expression) {
        String appId = ModConfig.get().wolframAppId;
        if (appId == null || appId.isBlank()) {
            return CompletableFuture.failedFuture(new IllegalStateException("請先至模組設定中填寫 WolframAlpha AppID！"));
        }

        return CompletableFuture.supplyAsync(() -> {
            try {
                String encodedQuery = URLEncoder.encode(expression, StandardCharsets.UTF_8);
                String url = String.format("https://api.wolframalpha.com/v1/result?appid=%s&i=%s", appId, encodedQuery);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .GET()
                        .build();

                HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() == 200) {
                    return response.body().trim();
                } else if (response.statusCode() == 501) {
                    throw new IllegalArgumentException("WolframAlpha 聽不懂這個數學算式或無法理解該語法。");
                } else {
                    throw new RuntimeException("API 連線失敗，代碼：" + response.statusCode());
                }
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage(), e);
            }
        });
    }
}
