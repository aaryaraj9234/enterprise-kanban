package com.kanban.client.view;

import com.kanban.client.api.AuthApiClient;
import com.kanban.client.config.ClientConfig;
import com.kanban.client.config.ThemeManager;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.ForgotPasswordRequest;
import com.kanban.common.dto.ForgotPasswordResponse;
import com.kanban.common.dto.LoginRequest;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.ResetPasswordRequest;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Swing authentication frame supporting Sign In, Registration, and Password Recovery via {@link SwingWorker}.
 */
public class AuthFrame extends JFrame {

    private final ClientConfig config;
    private final AuthApiClient authApiClient;
    private final Consumer<AuthResponse> onAuthenticated;

    private final JLabel statusLabel = new JLabel(" ");
    private final JTabbedPane tabbedPane = new JTabbedPane();

    private final JTextField loginIdentifierField = new JTextField(24);
    private final JPasswordField loginPasswordField = new JPasswordField(24);
    private final JButton loginButton = new JButton("Sign In");

    private final JTextField regUsernameField = new JTextField(24);
    private final JTextField regEmailField = new JTextField(24);
    private final JTextField regFullNameField = new JTextField(24);
    private final JPasswordField regPasswordField = new JPasswordField(24);
    private final JButton registerButton = new JButton("Create Account");

    private final JTextField forgotEmailField = new JTextField(24);
    private final JButton forgotButton = new JButton("Send Recovery Token");
    private final JTextField resetTokenField = new JTextField(24);
    private final JPasswordField resetNewPasswordField = new JPasswordField(24);
    private final JButton resetButton = new JButton("Reset Password");

    public AuthFrame(ClientConfig config, AuthApiClient authApiClient, Consumer<AuthResponse> onAuthenticated) {
        super("Enterprise Kanban — Sign In");
        this.config = config;
        this.authApiClient = authApiClient;
        this.onAuthenticated = onAuthenticated;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(540, 480));
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(12, 12));

        add(buildHeaderPanel(), BorderLayout.NORTH);
        add(buildTabbedPane(), BorderLayout.CENTER);
        add(buildStatusPanel(), BorderLayout.SOUTH);

        pack();
        setSize(new Dimension(560, 500));
        setLocationRelativeTo(null);
    }

    private JPanel buildHeaderPanel() {
        JPanel header = new JPanel(new BorderLayout(8, 4));
        header.setBorder(BorderFactory.createEmptyBorder(16, 20, 4, 20));

        JPanel titleBox = new JPanel();
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("Enterprise Kanban");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        JLabel subtitle = new JLabel("Server: " + config.serverBaseUrl());
        subtitle.setFont(subtitle.getFont().deriveFont(12f));

        titleBox.add(title);
        titleBox.add(Box.createVerticalStrut(2));
        titleBox.add(subtitle);

        JButton themeButton = new JButton("Toggle Theme");
        themeButton.addActionListener(e -> ThemeManager.toggle());

        header.add(titleBox, BorderLayout.WEST);
        header.add(themeButton, BorderLayout.EAST);
        return header;
    }

    private JTabbedPane buildTabbedPane() {
        tabbedPane.setBorder(BorderFactory.createEmptyBorder(4, 20, 4, 20));
        tabbedPane.addTab("Sign In", buildLoginPanel());
        tabbedPane.addTab("Register", buildRegisterPanel());
        tabbedPane.addTab("Recover Password", buildRecoveryPanel());
        return tabbedPane;
    }

    private JPanel buildLoginPanel() {
        JPanel panel = createFormPanel();
        GridBagConstraints gbc = baseConstraints();

        addFieldRow(panel, gbc, 0, "Username or Email", loginIdentifierField);
        addFieldRow(panel, gbc, 1, "Password", loginPasswordField);

        gbc.gridx = 1;
        gbc.gridy = 2;
        gbc.anchor = GridBagConstraints.EAST;
        gbc.fill = GridBagConstraints.NONE;
        loginButton.addActionListener(e -> performLogin());
        panel.add(loginButton, gbc);

        return panel;
    }

    private JPanel buildRegisterPanel() {
        JPanel panel = createFormPanel();
        GridBagConstraints gbc = baseConstraints();

        addFieldRow(panel, gbc, 0, "Username", regUsernameField);
        addFieldRow(panel, gbc, 1, "Email", regEmailField);
        addFieldRow(panel, gbc, 2, "Full Name", regFullNameField);
        addFieldRow(panel, gbc, 3, "Password", regPasswordField);

        gbc.gridx = 1;
        gbc.gridy = 4;
        gbc.anchor = GridBagConstraints.EAST;
        gbc.fill = GridBagConstraints.NONE;
        registerButton.addActionListener(e -> performRegister());
        panel.add(registerButton, gbc);

        return panel;
    }

    private JPanel buildRecoveryPanel() {
        JPanel panel = createFormPanel();
        GridBagConstraints gbc = baseConstraints();

        addFieldRow(panel, gbc, 0, "Account Email", forgotEmailField);
        gbc.gridx = 1;
        gbc.gridy = 1;
        gbc.anchor = GridBagConstraints.EAST;
        gbc.fill = GridBagConstraints.NONE;
        forgotButton.addActionListener(e -> performForgotPassword());
        panel.add(forgotButton, gbc);

        addFieldRow(panel, gbc, 2, "Reset Token", resetTokenField);
        addFieldRow(panel, gbc, 3, "New Password", resetNewPasswordField);
        gbc.gridx = 1;
        gbc.gridy = 4;
        gbc.anchor = GridBagConstraints.EAST;
        gbc.fill = GridBagConstraints.NONE;
        resetButton.addActionListener(e -> performResetPassword());
        panel.add(resetButton, gbc);

        return panel;
    }

    private JPanel buildStatusPanel() {
        JPanel statusPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        statusPanel.setBorder(BorderFactory.createEmptyBorder(0, 20, 12, 20));
        statusPanel.add(statusLabel);
        return statusPanel;
    }

    private void performLogin() {
        String identifier = loginIdentifierField.getText().trim();
        String password = new String(loginPasswordField.getPassword());
        if (identifier.isEmpty() || password.isEmpty()) {
            showStatus("Username/email and password are required.", true);
            return;
        }
        runAsync(
                "Signing in...",
                () -> authApiClient.login(new LoginRequest(identifier, password)),
                response -> {
                    loginPasswordField.setText("");
                    handleAuthenticated(response);
                }
        );
    }

    private void performRegister() {
        String username = regUsernameField.getText().trim();
        String email = regEmailField.getText().trim();
        String fullName = regFullNameField.getText().trim();
        String password = new String(regPasswordField.getPassword());
        if (username.isEmpty() || email.isEmpty() || fullName.isEmpty() || password.isEmpty()) {
            showStatus("All registration fields are required.", true);
            return;
        }
        runAsync(
                "Creating account...",
                () -> authApiClient.register(new RegisterRequest(username, email, password, fullName)),
                response -> {
                    regPasswordField.setText("");
                    handleAuthenticated(response);
                }
        );
    }

    private void performForgotPassword() {
        String email = forgotEmailField.getText().trim();
        if (email.isEmpty()) {
            showStatus("Enter your account email to request a recovery token.", true);
            return;
        }
        runAsync(
                "Requesting password recovery token...",
                () -> authApiClient.forgotPassword(new ForgotPasswordRequest(email)),
                response -> handleForgotPasswordResponse(response)
        );
    }

    private void performResetPassword() {
        String token = resetTokenField.getText().trim();
        String newPassword = new String(resetNewPasswordField.getPassword());
        if (token.isEmpty() || newPassword.isEmpty()) {
            showStatus("Reset token and new password are required.", true);
            return;
        }
        runAsync(
                "Resetting password...",
                () -> {
                    authApiClient.resetPassword(new ResetPasswordRequest(token, newPassword));
                    return Boolean.TRUE;
                },
                ignored -> {
                    resetTokenField.setText("");
                    resetNewPasswordField.setText("");
                    showStatus("Password reset succeeded. You can now sign in.", false);
                    tabbedPane.setSelectedIndex(0);
                }
        );
    }

    private void handleForgotPasswordResponse(ForgotPasswordResponse response) {
        if (response.devResetToken() != null && !response.devResetToken().isBlank()) {
            resetTokenField.setText(response.devResetToken());
            showStatus("Dev reset token issued and populated below.", false);
        } else {
            showStatus(response.message(), false);
        }
    }

    private void handleAuthenticated(AuthResponse response) {
        showStatus("Authenticated as " + response.user().username(), false);
        dispose();
        if (onAuthenticated != null) {
            onAuthenticated.accept(response);
        }
    }

    private <T> void runAsync(String pendingMessage, Supplier<T> task, Consumer<T> onSuccess) {
        setControlsEnabled(false);
        showStatus(pendingMessage, false);

        SwingWorker<T, Void> worker = new SwingWorker<>() {
            @Override
            protected T doInBackground() {
                return task.get();
            }

            @Override
            protected void done() {
                setControlsEnabled(true);
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    showStatus("Operation interrupted.", true);
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    String message = cause != null && cause.getMessage() != null
                            ? cause.getMessage()
                            : "Authentication request failed";
                    showStatus(message, true);
                }
            }
        };
        worker.execute();
    }

    private void setControlsEnabled(boolean enabled) {
        loginButton.setEnabled(enabled);
        registerButton.setEnabled(enabled);
        forgotButton.setEnabled(enabled);
        resetButton.setEnabled(enabled);
    }

    private void showStatus(String message, boolean isError) {
        statusLabel.setForeground(isError ? new Color(215, 75, 75) : new Color(75, 165, 115));
        statusLabel.setText(message);
    }

    private JPanel createFormPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 12, 16, 12));
        return panel;
    }

    private GridBagConstraints baseConstraints() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        return gbc;
    }

    private void addFieldRow(JPanel panel, GridBagConstraints gbc, int row, String label, JTextField field) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0.0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.anchor = GridBagConstraints.WEST;
        panel.add(new JLabel(label), gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        panel.add(field, gbc);
    }
}
