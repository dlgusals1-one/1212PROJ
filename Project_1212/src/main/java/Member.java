public class Member {
    public static final int MAX_WARNINGS = 3;

    private int id;
    private String username;
    private int warningCount;
    private String passwordHash;
    private String salt;
    private boolean isAdmin;

    public Member(int id, String username, int warningCount, String passwordHash, String salt, boolean isAdmin) {
        this.id = id;
        this.username = username;
        this.warningCount = warningCount;
        this.passwordHash = passwordHash;
        this.salt = salt;
        this.isAdmin = isAdmin;
    }

    public int getId() { return id; }
    public String getUsername() { return username; }
    public int getWarningCount() { return warningCount; }

    public boolean isAdmin() {
        return isAdmin;
    }

    public boolean checkPassword(String password) {
        return PasswordUtil.hash(password, salt).equals(passwordHash);
    }

    public boolean isBanned() {
        return warningCount >= MAX_WARNINGS;
    }
}