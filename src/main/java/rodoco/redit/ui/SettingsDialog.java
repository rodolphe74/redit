package rodoco.redit.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;

import rodoco.redit.service.EditorStateService;
import rodoco.redit.service.EditorStateService.ToolBinaries;

public class SettingsDialog extends JDialog {

	private static final long serialVersionUID = 1L;

	private final EditorStateService stateService;
	private final JTextField clangdField;
	private final JTextField pylspField;
	private final JTextField povrayField;
	private boolean saved = false;

	public SettingsDialog(Frame owner, EditorStateService stateService) {
		super(owner, "Configuration", true);
		this.stateService = stateService;

		ToolBinaries current = stateService.getToolBinaries();
		clangdField = new JTextField(current.clangd(), 28);
		pylspField = new JTextField(current.pylsp(), 28);
		povrayField = new JTextField(current.povray(), 28);

		initComponents();
		pack();
		setMinimumSize(getSize());
		setLocationRelativeTo(owner);
	}

	private void initComponents() {
		JPanel formPanel = new JPanel(new GridBagLayout());
		formPanel.setBorder(BorderFactory.createEmptyBorder(12, 12, 8, 12));

		GridBagConstraints gbc = new GridBagConstraints();
		gbc.insets = new Insets(4, 4, 4, 4);
		gbc.anchor = GridBagConstraints.WEST;

		addBinaryRow(formPanel, gbc, 0, "Binaire clangd :", clangdField);
		addBinaryRow(formPanel, gbc, 1, "Binaire pylsp :", pylspField);
		addBinaryRow(formPanel, gbc, 2, "Binaire povray :", povrayField);

		gbc.gridx = 0;
		gbc.gridy = 3;
		gbc.gridwidth = 3;
		gbc.fill = GridBagConstraints.HORIZONTAL;
		JLabel hintLabel = new JLabel("Laisser vide pour utiliser le binaire disponible dans le PATH.");
		formPanel.add(hintLabel, gbc);

		JButton cancelButton = new JButton("Annuler");
		cancelButton.addActionListener(e -> dispose());

		JButton saveButton = new JButton("Enregistrer");
		saveButton.addActionListener(e -> onSave());

		JPanel buttonsPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
		buttonsPanel.add(cancelButton);
		buttonsPanel.add(saveButton);

		setLayout(new BorderLayout());
		add(formPanel, BorderLayout.CENTER);
		add(buttonsPanel, BorderLayout.SOUTH);

		getRootPane().setDefaultButton(saveButton);
		getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
				JComponent.WHEN_IN_FOCUSED_WINDOW);
	}

	private void addBinaryRow(JPanel panel, GridBagConstraints gbc, int row, String labelText, JTextField field) {
		gbc.gridwidth = 1;
		gbc.fill = GridBagConstraints.NONE;
		gbc.weightx = 0.0;
		gbc.gridx = 0;
		gbc.gridy = row;
		panel.add(new JLabel(labelText), gbc);

		gbc.fill = GridBagConstraints.HORIZONTAL;
		gbc.weightx = 1.0;
		gbc.gridx = 1;
		panel.add(field, gbc);

		JButton browseButton = new JButton("Parcourir...");
		browseButton.addActionListener(e -> chooseBinary(field));

		gbc.fill = GridBagConstraints.NONE;
		gbc.weightx = 0.0;
		gbc.gridx = 2;
		panel.add(browseButton, gbc);
	}

	private void chooseBinary(JTextField targetField) {
		String current = targetField.getText().trim();
		JFileChooser chooser = new JFileChooser();
		chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
		if (!current.isEmpty()) {
			File currentFile = new File(current);
			if (currentFile.isFile()) {
				chooser.setSelectedFile(currentFile);
			} else if (currentFile.getParentFile() != null && currentFile.getParentFile().isDirectory()) {
				chooser.setCurrentDirectory(currentFile.getParentFile());
			}
		}
		if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
			targetField.setText(chooser.getSelectedFile().getAbsolutePath());
		}
	}

	private void onSave() {
		ToolBinaries binaries = new ToolBinaries(clangdField.getText(), pylspField.getText(), povrayField.getText());
		try {
			stateService.saveToolBinaries(binaries);
			saved = true;
			dispose();
		} catch (IOException ex) {
			JOptionPane.showMessageDialog(this, "Impossible d'enregistrer la configuration :\n" + ex.getMessage(),
					"Erreur", JOptionPane.ERROR_MESSAGE);
		}
	}

	public boolean isSaved() {
		return saved;
	}
}