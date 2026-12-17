import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class PlusZoneDAO extends DAOAb<PlusSmokingZone> {

    public static final int REPORT_LIMIT = 2;

    public enum AddResult { SUCCESS, BANNED, FAILED }
    public enum ReportResult { REPORTED, REMOVED, OWN_ZONE, ALREADY_REPORTED, NOT_FOUND, FAILED }

    private static final String SELECT_BASE =
            "SELECT z.id, z.name, z.address, z.latitude, z.longitude, z.member_id, m.username, z.status "
                    + "FROM plus_zone z JOIN member m ON z.member_id = m.id";

    private MemberDAO memberDAO = new MemberDAO();

    @Override
    protected PlusSmokingZone mapRow(ResultSet rs) throws SQLException {
        return new PlusSmokingZone(
                rs.getInt("id"),
                rs.getString("name"),
                rs.getString("address"),
                rs.getDouble("latitude"),
                rs.getDouble("longitude"),
                rs.getInt("member_id"),
                rs.getString("username"),
                rs.getString("status"));
    }

    public AddResult add(Member member, String name, String address, double lat, double lon) {
        Member fresh = memberDAO.findById(member.getId());
        if (fresh == null) return AddResult.FAILED;
        if (fresh.isBanned()) return AddResult.BANNED;

        int n = update("INSERT INTO plus_zone (name, address, latitude, longitude, member_id, status) "
                + "VALUES (?, ?, ?, ?, ?, 'PENDING')", name, address, lat, lon, member.getId());
        return n == 1 ? AddResult.SUCCESS : AddResult.FAILED;
    }

    public ReportResult report(int zoneId, Member reporter) {
        PlusSmokingZone zone = queryOne(SELECT_BASE + " WHERE z.id = ? AND z.status = 'ACTIVE'", zoneId);
        if (zone == null) return ReportResult.NOT_FOUND;
        if (zone.getOwnerId() == reporter.getId()) return ReportResult.OWN_ZONE;

        int saved = update("INSERT INTO zone_report (zone_id, member_id) VALUES (?, ?)", zoneId, reporter.getId());
        if (saved == DUPLICATE) return ReportResult.ALREADY_REPORTED;
        if (saved != 1) return ReportResult.FAILED;

        int removed = update("UPDATE plus_zone SET status = 'REMOVED' "
                        + "WHERE id = ? AND status = 'ACTIVE' "
                        + "AND (SELECT COUNT(*) FROM zone_report WHERE zone_id = ?) >= ?",
                zoneId, zoneId, REPORT_LIMIT);

        if (removed == 1) {
            update("UPDATE member SET warning_count = warning_count + 1 WHERE id = ?", zone.getOwnerId());
            return ReportResult.REMOVED;
        }
        return ReportResult.REPORTED;
    }

    public List<PlusSmokingZone> findNearest(double lat, double lon) {
        List<PlusSmokingZone> list = query(SELECT_BASE + " WHERE z.status = 'ACTIVE'");
        list.sort((a, b) -> Double.compare(a.distanceFrom(lat, lon), b.distanceFrom(lat, lon)));
        return list;
    }

    public PlusSmokingZone findLatestByOwner(int ownerId) {
        return queryOne(SELECT_BASE + " WHERE z.member_id = ? AND z.status = 'ACTIVE' ORDER BY z.id DESC LIMIT 1", ownerId);
    }

    public List<PlusSmokingZone> findAllForAdmin() {
        return query(SELECT_BASE + " ORDER BY z.id DESC");
    }

    public boolean deleteZoneAdmin(int zoneId) {
        update("DELETE FROM zone_report WHERE zone_id = ?", zoneId);
        return update("DELETE FROM plus_zone WHERE id = ?", zoneId) > 0;
    }

    public void deleteAllZonesByUser(int memberId) {
        update("DELETE FROM zone_report WHERE zone_id IN (SELECT id FROM plus_zone WHERE member_id = ?)", memberId);
        update("DELETE FROM plus_zone WHERE member_id = ?", memberId);
    }

    public boolean approveZoneAdmin(int zoneId) {
        update("DELETE FROM zone_report WHERE zone_id = ?", zoneId);
        return update("UPDATE plus_zone SET status = 'ACTIVE' WHERE id = ?", zoneId) > 0;
    }
    public int getReportCount(int zoneId) {
        String sql = "SELECT COUNT(*) AS cnt FROM zone_report WHERE zone_id = ?";
        try (var conn = Db.getConnection();
             var ps = conn.prepareStatement(sql)) {
            ps.setInt(1, zoneId);
            try (var rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("cnt");
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return 0;
    }
    public boolean hasReported(int zoneId, int memberId) {
        String sql = "SELECT COUNT(*) FROM zone_report WHERE zone_id = ? AND member_id = ?";
        try (var conn = Db.getConnection();
             var ps = conn.prepareStatement(sql)) {
            ps.setInt(1, zoneId);
            ps.setInt(2, memberId);
            try (var rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) > 0;
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }

    public boolean cancelReport(int zoneId, int memberId) {
        String sql = "DELETE FROM zone_report WHERE zone_id = ? AND member_id = ?";
        return update(sql, zoneId, memberId) > 0;
    }
}