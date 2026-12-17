import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class ZoneDAO extends DAOAb<SmokingZone> {

    @Override
    protected SmokingZone mapRow(ResultSet rs) throws SQLException {
        return new SmokingZone(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getString("address"),
                rs.getDouble("latitude"),
                rs.getDouble("longitude"));
    }

    public List<SmokingZone> findAll() {
        return query("SELECT * FROM smoking_zone");
    }

    public List<SmokingZone> findNearest(double lat, double lon) {
        List<SmokingZone> list = findAll();
        list.sort((a, b) -> Double.compare(a.distanceFrom(lat, lon), b.distanceFrom(lat, lon)));
        return list;
    }

    //같은 이름과 주소가 이미 있는지 확인
    public boolean exists(String name, String address) {
        return queryOne("SELECT * FROM smoking_zone WHERE name = ? AND address = ?", name, address) != null;
    }
    public void deleteAll() {
        update("DELETE FROM smoking_zone");
    }

    public void insert(String name, String address, double lat, double lon) {
        update("INSERT INTO smoking_zone (name, address, latitude, longitude) VALUES (?, ?, ?, ?)",
                name, address, lat, lon);
    }
}