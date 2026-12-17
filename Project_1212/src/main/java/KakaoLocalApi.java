import com.google.gson.*;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
        import java.nio.charset.StandardCharsets;

public class KakaoLocalApi {
    private static final String REST_API_KEY = "7a7e35d922eb5064b38b0037b99b37af";

    public double[] searchCoord(String keyword) {
        return request("keyword", keyword);
    }

    public double[] searchAddress(String address) {
        return request("address", address);
    }

    private double[] request(String type, String query) {
        try {
            String url = "https://dapi.kakao.com/v2/local/search/" + type + ".json?size=1&query="
                    + URLEncoder.encode(query, StandardCharsets.UTF_8);

            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).header("Authorization", "KakaoAK " + REST_API_KEY).build();

            HttpResponse<String> res = HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                System.out.println("카카오 응답 오류: " + res.statusCode() + " " + res.body());
                return null;
            }

            JsonArray docs = JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("documents");
            if (docs == null || docs.size() == 0) return null;

            JsonObject first = docs.get(0).getAsJsonObject();
            double lat = first.get("y").getAsDouble(); //위도
            double lon = first.get("x").getAsDouble(); //경도
            return new double[]{lat, lon};
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }
}