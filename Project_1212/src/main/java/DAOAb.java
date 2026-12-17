import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public abstract class DAOAb<T> {
    protected static final int DUPLICATE = -2; // update가 중복일 때 돌려주는 숫자

    protected abstract T mapRow(ResultSet rs) throws SQLException;

    protected List<T> query(String sql, Object... params) {
        List<T> list = new ArrayList<>();
        try (Connection conn = Db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }

    protected T queryOne(String sql, Object... params) {
        List<T> list = query(sql, params);
        return list.isEmpty() ? null : list.get(0);
    }

    protected int update(String sql, Object... params) {
        try (Connection conn = Db.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        } catch (SQLIntegrityConstraintViolationException e) {
            return DUPLICATE;
        } catch (SQLException e) {
            e.printStackTrace();
            return -1;
        }
    }

    private void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
    }
}