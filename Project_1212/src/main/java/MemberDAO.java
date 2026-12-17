import java.sql.ResultSet;
import java.sql.SQLException;

public class MemberDAO extends DAOAb<Member> {

    @Override
    protected Member mapRow(ResultSet rs) throws SQLException {
        return new Member(
                rs.getInt("id"),
                rs.getString("username"),
                rs.getInt("warning_count"),
                rs.getString("password_hash"),
                rs.getString("salt"),
                rs.getBoolean("is_admin"));
    }

    public enum SignUpResult { SUCCESS, DUPLICATE_ID, FAILED }

    public SignUpResult signUp(String username, String password) {
        String salt = PasswordUtil.newSalt();
        String hash = PasswordUtil.hash(password, salt);
        int result = update("INSERT INTO member (username, password_hash, salt) VALUES (?, ?, ?)",
                username, hash, salt);

        if (result == 1) return SignUpResult.SUCCESS;
        if (result == DUPLICATE) return SignUpResult.DUPLICATE_ID;
        return SignUpResult.FAILED;
    }

    public Member login(String username, String password) {
        Member m = queryOne("SELECT * FROM member WHERE username = ?", username);
        if (m != null && m.checkPassword(password)) {
            return m;
        }
        return null;
    }

    public Member findById(int id) {
        return queryOne("SELECT * FROM member WHERE id = ?", id);
    }
    public boolean deleteUser(int id) {
        update("DELETE FROM zone_report WHERE member_id = ?", id);
        update("DELETE FROM zone_report WHERE zone_id IN (SELECT id FROM plus_zone WHERE member_id = ?)", id);
        update("DELETE FROM plus_zone WHERE member_id = ?", id);
        int res = update("DELETE FROM member WHERE id = ?", id);
        return res > 0;
    }
    public boolean banUser(int id){
        int res = update("UPDATE member SET warning_count = ? WHERE id = ?", Member.MAX_WARNINGS, id);
        return res > 0;
    }
    public boolean unbanUser(int id) {
        int res = update("UPDATE member SET warning_count = 0 WHERE id = ?", id);
        return res > 0;
    }
}