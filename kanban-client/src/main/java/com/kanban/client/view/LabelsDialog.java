package com.kanban.client.view;

import com.kanban.client.api.TenantApiClient;
import com.kanban.common.dto.CreateLabelRequest;
import com.kanban.common.dto.LabelDto;
import com.kanban.common.dto.ProjectDto;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.util.List;
import java.util.function.Consumer;

/**
 * Dialog managing project-scoped colored labels.
 */
public class LabelsDialog extends JDialog {

    private final TenantApiClient tenantApiClient;
    private final String accessToken;
    private final ProjectDto project;
    private final Consumer<String> onInfo;
    private final Consumer<String> onError;

    private final DefaultListModel<LabelDto> labelModel = new DefaultListModel<>();
    private final JList<LabelDto> labelList = new JList<>(labelModel);
    private final JTextField nameField = new JTextField(14);
    private final JTextField colorField = new JTextField("#3B82F6", 8);
    private final JButton createButton = new JButton("Add Label");
    private final JButton deleteButton = new JButton("Delete Selected");

    public LabelsDialog(
            Frame owner,
            TenantApiClient tenantApiClient,
            String accessToken,
            ProjectDto project,
            Consumer<String> onInfo,
            Consumer<String> onError
    ) {
        super(owner, "[" + project.projectKey() + "] Project Labels", true);
        this.tenantApiClient = tenantApiClient;
        this.accessToken = accessToken;
        this.project = project;
        this.onInfo = onInfo;
        this.onError = onError;

        setSize(460, 340);
        setLocationRelativeTo(owner);

        labelList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof LabelDto label) {
                    setText(label.name() + " (" + label.colorHex() + ")");
                    if (!isSelected) {
                        try {
                            setForeground(Color.decode(label.colorHex()));
                        } catch (Exception ignored) {
                            // Keep default foreground
                        }
                    }
                }
                return this;
            }
        });

        JPanel form = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        form.add(new JLabel("Name:"));
        form.add(nameField);
        form.add(new JLabel("Hex:"));
        form.add(colorField);
        form.add(createButton);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(e -> dispose());
        footer.add(deleteButton);
        footer.add(closeBtn);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        root.add(form, BorderLayout.NORTH);
        root.add(new JScrollPane(labelList), BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        createButton.addActionListener(e -> createLabel());
        deleteButton.addActionListener(e -> deleteSelectedLabel());

        loadLabels();
    }

    private void loadLabels() {
        new SwingWorker<List<LabelDto>, Void>() {
            @Override
            protected List<LabelDto> doInBackground() {
                return tenantApiClient.listProjectLabels(accessToken, project.id());
            }

            @Override
            protected void done() {
                try {
                    labelModel.clear();
                    for (LabelDto l : get()) {
                        labelModel.addElement(l);
                    }
                } catch (Exception ex) {
                    handleError("Failed to load labels", ex);
                }
            }
        }.execute();
    }

    private void createLabel() {
        String name = nameField.getText().trim();
        String hex = colorField.getText().trim();
        if (name.isEmpty()) {
            onError.accept("Enter a label name.");
            return;
        }
        createButton.setEnabled(false);
        new SwingWorker<LabelDto, Void>() {
            @Override
            protected LabelDto doInBackground() {
                return tenantApiClient.createProjectLabel(accessToken, project.id(), new CreateLabelRequest(name, hex));
            }

            @Override
            protected void done() {
                createButton.setEnabled(true);
                try {
                    LabelDto created = get();
                    nameField.setText("");
                    onInfo.accept("Created label '" + created.name() + "'.");
                    loadLabels();
                } catch (Exception ex) {
                    handleError("Failed to create label", ex);
                }
            }
        }.execute();
    }

    private void deleteSelectedLabel() {
        LabelDto selected = labelList.getSelectedValue();
        if (selected == null) {
            onError.accept("Select a label first.");
            return;
        }
        deleteButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                tenantApiClient.deleteProjectLabel(accessToken, project.id(), selected.id());
                return null;
            }

            @Override
            protected void done() {
                deleteButton.setEnabled(true);
                try {
                    get();
                    loadLabels();
                } catch (Exception ex) {
                    handleError("Failed to delete label", ex);
                }
            }
        }.execute();
    }

    private void handleError(String prefix, Exception ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        onError.accept(prefix + ": " + cause.getMessage());
    }
}
