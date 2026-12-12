package com.kanban.client.view;

import com.kanban.client.api.AuthApiClient;
import com.kanban.common.dto.ChangePasswordRequest;
import com.kanban.common.dto.UpdateProfileRequest;
import com.kanban.common.dto.UserProfileDto;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.nio.file.Files;
import java.util.function.Consumer;

/**
 * Dialog managing user profile updates, password changes, and avatar uploads.
 */
public class ProfileDialog extends JDialog {

    private final AuthApiClient authApiClient;
    private final String accessToken;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private final JTextField fullNameField = new JTextField(24);
    private final JTextField emailField = new JTextField(24);
    private final JLabel roleLabel = new JLabel();
    private final JLabel avatarLabel = new JLabel("No avatar uploaded");
    private final JButton saveProfileButton = new JButton("Save Profile");
    private final JButton uploadAvatarButton = new JButton("Upload Avatar");

    private final JPasswordField currentPasswordField = new JPasswordField(20);
    private final JPasswordField newPasswordField = new JPasswordField(20);
    private final JButton changePasswordButton = new JButton("Change Password");

    public ProfileDialog(
            Frame owner,
            AuthApiClient authApiClient,
            String accessToken,
            UserProfileDto initialProfile,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        super(owner, "Account & Profile Settings", true);
        this.authApiClient = authApiClient;
        this.accessToken = accessToken;
        this.onInfo = onInfo;
        this.onError = onError;

        setSize(520, 340);
        setLocationRelativeTo(owner);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Profile & Avatar", buildProfileTab());
        tabs.addTab("Security", buildPasswordTab());

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());
        footer.add(closeBtn);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(tabs, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        applyProfile(initialProfile);
        loadFreshProfile();
    }

    private JPanel buildProfileTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        addRow(panel, gbc, 0, "System Role:", roleLabel);
        addRow(panel, gbc, 1, "Full Name:", fullNameField);
        addRow(panel, gbc, 2, "Email:", emailField);
        addRow(panel, gbc, 3, "Avatar:", avatarLabel);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.add(uploadAvatarButton);
        actions.add(saveProfileButton);
        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 2;
        panel.add(actions, gbc);

        saveProfileButton.addActionListener(e -> saveProfile());
        uploadAvatarButton.addActionListener(e -> uploadAvatar());
        return panel;
    }

    private JPanel buildPasswordTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 5, 5, 5);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        addRow(panel, gbc, 0, "Current Password:", currentPasswordField);
        addRow(panel, gbc, 1, "New Password (min 8):", newPasswordField);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(changePasswordButton);
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.gridwidth = 2;
        panel.add(actions, gbc);

        changePasswordButton.addActionListener(e -> changePassword());
        return panel;
    }

    private void addRow(JPanel panel, GridBagConstraints gbc, int row, String label, java.awt.Component comp) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.weightx = 0;
        panel.add(new JLabel(label), gbc);
        gbc.gridx = 1;
        gbc.weightx = 1;
        panel.add(comp, gbc);
    }

    private void applyProfile(UserProfileDto profile) {
        if (profile == null) {
            return;
        }
        fullNameField.setText(profile.fullName());
        emailField.setText(profile.email());
        roleLabel.setText(profile.systemRole().name() + " (@" + profile.username() + ")");
        avatarLabel.setText(profile.avatarPath() != null && !profile.avatarPath().isBlank()
                ? profile.avatarPath()
                : "No avatar uploaded");
    }

    private void loadFreshProfile() {
        new SwingWorker<UserProfileDto, Void>() {
            @Override
            protected UserProfileDto doInBackground() {
                return authApiClient.getProfile(accessToken);
            }

            @Override
            protected void done() {
                try {
                    applyProfile(get());
                } catch (Exception ignored) {
                    // Keep initial profile snapshot if refresh fails
                }
            }
        }.execute();
    }

    private void saveProfile() {
        UpdateProfileRequest req = new UpdateProfileRequest(
                fullNameField.getText().trim(),
                emailField.getText().trim()
        );
        saveProfileButton.setEnabled(false);
        new SwingWorker<UserProfileDto, Void>() {
            @Override
            protected UserProfileDto doInBackground() {
                return authApiClient.updateProfile(accessToken, req);
            }

            @Override
            protected void done() {
                saveProfileButton.setEnabled(true);
                try {
                    UserProfileDto updated = get();
                    applyProfile(updated);
                    onInfo.accept("Profile updated for @" + updated.username());
                } catch (Exception ex) {
                    handleError("Failed to update profile", ex);
                }
            }
        }.execute();
    }

    private void uploadAvatar() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Images (PNG, JPG)", "png", "jpg", "jpeg"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        uploadAvatarButton.setEnabled(false);
        new SwingWorker<UserProfileDto, Void>() {
            @Override
            protected UserProfileDto doInBackground() throws Exception {
                byte[] bytes = Files.readAllBytes(file.toPath());
                String contentType = Files.probeContentType(file.toPath());
                return authApiClient.uploadAvatar(accessToken, file.getName(), contentType, bytes);
            }

            @Override
            protected void done() {
                uploadAvatarButton.setEnabled(true);
                try {
                    UserProfileDto updated = get();
                    applyProfile(updated);
                    onInfo.accept("Uploaded new avatar image.");
                } catch (Exception ex) {
                    handleError("Failed to upload avatar", ex);
                }
            }
        }.execute();
    }

    private void changePassword() {
        String current = new String(currentPasswordField.getPassword());
        String next = new String(newPasswordField.getPassword());
        if (current.isEmpty() || next.length() < 8) {
            onError.accept("Enter current password and a new password of at least 8 characters.");
            return;
        }
        changePasswordButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                authApiClient.changePassword(accessToken, new ChangePasswordRequest(current, next));
                return null;
            }

            @Override
            protected void done() {
                changePasswordButton.setEnabled(true);
                try {
                    get();
                    currentPasswordField.setText("");
                    newPasswordField.setText("");
                    onInfo.accept("Password changed successfully.");
                } catch (Exception ex) {
                    handleError("Failed to change password", ex);
                }
            }
        }.execute();
    }

    private void handleError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
