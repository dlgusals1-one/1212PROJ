import javax.swing.*;
import java.awt.*;

public class LoginDialog extends JDialog {
    private JTextField usernameField = new JTextField(15);
    private JPasswordField passwordField = new JPasswordField(15);
    private JLabel messageLabel = new JLabel(" ");

    private MemberDAO dao;
    private Member loggedIn = null; //회원

    public LoginDialog(JFrame owner, MemberDAO dao) {
        super(owner, "로그인 / 회원가입", true);
        this.dao = dao;

        JPanel form = new JPanel(new GridLayout(2, 2, 8, 8));
        form.setBorder(BorderFactory.createEmptyBorder(15, 15, 5, 15));
        form.add(new JLabel("아이디"));
        form.add(usernameField);
        form.add(new JLabel("비밀번호"));
        form.add(passwordField);

        JButton loginButton = new JButton("로그인");
        JButton signUpButton = new JButton("회원가입");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 5));
        buttons.add(loginButton);
        buttons.add(signUpButton);

        messageLabel.setHorizontalAlignment(SwingConstants.CENTER);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 15, 10, 15));
        bottom.add(messageLabel, BorderLayout.NORTH);
        bottom.add(buttons, BorderLayout.CENTER);

        add(form, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        loginButton.addActionListener(e -> doLogin());
        signUpButton.addActionListener(e -> doSignUp());
        getRootPane().setDefaultButton(loginButton); //엔터 로그인 버튼

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack(); //창 크기를 자동으로
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    //로그인한 회원
    public Member getLoggedIn() {
        return loggedIn;
    }

    private void doLogin() {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());

        if (username.isEmpty() || password.isEmpty()) {
            showMessage("아이디와 비밀번호를 입력해 주세요:", true);
            return;
        }

        Member m = dao.login(username, password);
        if (m == null) {
            showMessage("다시 입력해 주세요.", true);
            passwordField.setText("");
            return;
        }

        loggedIn = m;
        dispose(); //창닫기 -> setVisible(true)를 부른 곳의 다음 줄이 실행
    }

    private void doSignUp() {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());

        if (!username.matches("[A-Za-z0-9_]{3,20}")) {
            showMessage("아이디는 영어, 숫자, _ 로 3~20글자로 작성.", true);
            return;
        }
        if (password.length() < 4) {
            showMessage("비밀번호는 4글자 이상.", true);
            return;
        }

        switch (dao.signUp(username, password)) {
            case SUCCESS:
                passwordField.setText("");
                showMessage("가입 완료! 이제 로그인해 주세요.", false);
                break;
            case DUPLICATE_ID:
                showMessage("중복된 아이디.", true);
                break;
            default:
                showMessage("오류, 잠시 후 다시 시도해 주세요.", true);
        }
    }

    private void showMessage(String text, boolean error) {
        messageLabel.setForeground(error ? new Color(200, 40, 40) : new Color(30, 130, 60));
        messageLabel.setText(text);
        pack(); //글자가 길면 창을 늘린다
    }
}