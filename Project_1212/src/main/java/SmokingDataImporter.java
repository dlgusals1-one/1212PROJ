import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class SmokingDataImporter {
    private static final String DATA_FOLDER = "data";
    private static final boolean USE_KAKAO = true;
    private static final boolean CLEAR_FIRST = false;
    private static final String NEED_FILE = "need_coords.csv";

    public static void main(String[] args) throws IOException {
        if (!Files.isDirectory(Paths.get(DATA_FOLDER))) {
            System.out.println("'" + DATA_FOLDER + "' 폴더가 없어요. 프로젝트 폴더 안에 만들어 주세요.");
            return;
        }

        ZoneDAO dao = new ZoneDAO();
        KakaoLocalApi api = new KakaoLocalApi();
        if (CLEAR_FIRST) dao.deleteAll();

        List<Path> files;
        try (Stream<Path> s = Files.list(Paths.get(DATA_FOLDER))) {
            files = s.filter(p -> p.toString().toLowerCase().endsWith(".csv"))
                    .sorted().collect(Collectors.toList());
        }

        int[] stat = new int[3];                  //저장, 이미 있어서 건너뜀, 좌표 없음
        List<String[]> need = new ArrayList<>();

        for (Path file : files) {
            importFile(file, dao, api, stat, need);
        }

        System.out.println("저장 " + stat[0] + "개 / 이미 있어서 건너뜀 " + stat[1] + "개 / 좌표 없음 " + stat[2] + "개");

        Path needPath = Paths.get(DATA_FOLDER, NEED_FILE);
        if (need.isEmpty()) {
            Files.deleteIfExists(needPath);
        } else {
            writeNeedFile(needPath, need);
            System.out.println("좌표가 없는 " + need.size() + "개는 " + needPath
                    + " 에 모아 뒀어요. 위도, 경도를 채우고 다시 실행해 주세요.");
        }
    }

    private static void importFile(Path file, ZoneDAO dao, KakaoLocalApi api,
                                   int[] stat, List<String[]> need) throws IOException {
        String text = decode(Files.readAllBytes(file));
        List<String> lines = Arrays.stream(text.split("\\r?\\n"))
                .filter(l -> !l.isBlank()).collect(Collectors.toList());
        if (lines.size() < 2) {
            System.out.println("[" + file.getFileName() + "] 데이터가 없어요.");
            return;
        }

        char delim = detectDelimiter(lines.get(0));
        List<String> header = splitLine(lines.get(0), delim);

        int districtCol = findCol(header, "자치구", "시군구", "구");
        int typeCol = findCol(header, "구분", "유형", "종류", "형태");
        int addrCol = findCol(header, "도로명주소", "주소", "소재지", "위치");
        int nameCol = findCol(header, "상세위치", "장소명", "시설명", "명칭", "이름", "name");
        int latCol = findCol(header, "위도", "latitude", "lat", "y좌표", "y");
        int lonCol = findCol(header, "경도", "longitude", "lon", "lng", "x좌표", "x");

        System.out.println("[" + file.getFileName() + "] 이름=" + colName(header, nameCol)
                + ", 주소=" + colName(header, addrCol) + ", 구분=" + colName(header, typeCol)
                + ", 위도=" + colName(header, latCol) + ", 경도=" + colName(header, lonCol));

        if (nameCol < 0 && addrCol < 0) {
            System.out.println("  이름이나 주소로 쓸 열을 찾지 못해서 건너뛰어요.");
            return;
        }

        for (int i = 1; i < lines.size(); i++) {
            List<String> c = splitLine(lines.get(i), delim);
            String district = cell(c, districtCol);
            String type = cell(c, typeCol);
            String location = cell(c, addrCol);
            String detail = cell(c, nameCol);

            String name = detail.isEmpty() ? location : detail;
            if (name.isEmpty()) continue;
            if (!type.isEmpty()) name += " (" + type + ")";

            boolean isAddress = looksLikeAddress(location);
            String address = isAddress ? location.replaceAll("(\\S+구) \\1", "$1") : district;
            if (address.isEmpty()) address = location;

            if (dao.exists(name, address)) {
                stat[1]++;
                continue;
            }

            double[] pos = readCoord(cell(c, latCol), cell(c, lonCol));
            if (pos == null && USE_KAKAO) {
                pos = geocode(api, district, location, detail.isEmpty() ? location : detail, isAddress);
            }

            if (pos == null) {
                stat[2]++;
                need.add(new String[]{district, type, location, detail});
                continue;
            }

            dao.insert(name, address, pos[0], pos[1]);
            stat[0]++;
        }
    }

    private static double[] geocode(KakaoLocalApi api, String district, String location,
                                    String detail, boolean isAddress) {
        if (isAddress) {
            double[] p = api.searchAddress(location);
            if (p != null) return p;
        }
        String[] words = detail.split("\\s+");
        String prefix = district.isEmpty() ? "" : district + " ";
        for (int n = words.length, tries = 0; n >= 1 && tries < 3; n--, tries++) {
            double[] p = api.searchCoord(prefix + String.join(" ", Arrays.copyOf(words, n)));
            if (p != null) return p;
        }
        return null;
    }

    private static double[] readCoord(String latText, String lonText) {
        try {
            double lat = Double.parseDouble(latText.trim());
            double lon = Double.parseDouble(lonText.trim());
            if (lat > 90 && lon <= 90) {
                double t = lat;
                lat = lon;
                lon = t;
            }
            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return null;
            return new double[]{lat, lon};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean looksLikeAddress(String s) {
        return s.matches(".*(로|길)\\s*\\d+.*") || s.matches(".*[동리가]\\s*\\d+(-\\d+)?\\s*$");
    }

    private static String decode(byte[] raw) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(raw)).toString().replace("\uFEFF", "");
        } catch (CharacterCodingException e) {
            return new String(raw, Charset.forName("MS949"));
        }
    }

    private static char detectDelimiter(String header) {
        int comma = count(header, ','), tab = count(header, '\t'), semi = count(header, ';');
        if (tab > comma && tab >= semi) return '\t';
        if (semi > comma) return ';';
        return ',';
    }

    private static int count(String s, char ch) {
        int n = 0;
        for (char c : s.toCharArray()) if (c == ch) n++;
        return n;
    }

    private static List<String> splitLine(String line, char delim) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuote && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else {
                    inQuote = !inQuote;
                }
            } else if (ch == delim && !inQuote) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    private static int findCol(List<String> header, String... names) {
        for (String n : names)
            for (int i = 0; i < header.size(); i++)
                if (normalize(header.get(i)).equals(n)) return i;
        for (String n : names)
            if (n.length() >= 2)
                for (int i = 0; i < header.size(); i++)
                    if (normalize(header.get(i)).contains(n)) return i;
        return -1;
    }

    private static String normalize(String s) {
        return s.replace(" ", "").toLowerCase();
    }

    private static String cell(List<String> c, int col) {
        return (col >= 0 && col < c.size()) ? c.get(col) : "";
    }

    private static String colName(List<String> header, int col) {
        return col >= 0 ? header.get(col) : "(없음)";
    }

    private static void writeNeedFile(Path path, List<String[]> need) throws IOException {
        StringBuilder sb = new StringBuilder("\uFEFF자치구,구분,위치,상세위치,위도,경도\n"); // 맨 앞 \uFEFF: 엑셀에서 한글이 안 깨지게
        for (String[] r : need) {
            sb.append(quote(r[0])).append(',').append(quote(r[1])).append(',')
                    .append(quote(r[2])).append(',').append(quote(r[3])).append(",,\n");
        }
        Files.write(path, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String quote(String s) {
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}