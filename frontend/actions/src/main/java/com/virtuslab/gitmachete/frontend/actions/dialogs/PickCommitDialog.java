package com.virtuslab.gitmachete.frontend.actions.dialogs;

import java.awt.BorderLayout;
import java.awt.Dimension;

import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListSelectionModel;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.ValidationInfo;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import io.vavr.collection.List;
import lombok.val;
import org.checkerframework.checker.guieffect.qual.UIEffect;
import org.checkerframework.checker.nullness.qual.Nullable;

import com.virtuslab.gitmachete.backend.api.ICommitOfManagedBranch;

public final class PickCommitDialog extends DialogWrapper {

  private final List<ICommitOfManagedBranch> commits;
  private final JList<String> jList;
  private final String headerText;
  private final String okButtonText;

  @UIEffect
  public PickCommitDialog(Project project, String title, String headerText,
      String okButtonText, List<ICommitOfManagedBranch> commits) {
    super(project);
    this.commits = commits;
    this.headerText = headerText;
    this.okButtonText = okButtonText;

    val model = new DefaultListModel<String>();
    for (val c : commits) {
      model.addElement(c.getShortHash() + "  " + c.getShortMessage());
    }
    this.jList = new JList<>(model);
    this.jList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    if (!commits.isEmpty()) {
      this.jList.setSelectedIndex(0);
    }

    setTitle(title);
    setOKButtonText(okButtonText);
    init();
  }

  @Override
  @UIEffect
  protected @Nullable JComponent createCenterPanel() {
    val panel = new JPanel(new BorderLayout(10, 10));
    panel.setPreferredSize(new Dimension(560, 360));

    val header = new JBLabel(headerText);
    panel.add(header, BorderLayout.NORTH);

    val scroll = new JBScrollPane(jList);
    scroll.setPreferredSize(new Dimension(540, 300));
    panel.add(scroll, BorderLayout.CENTER);

    return panel;
  }

  @Override
  @UIEffect
  protected @Nullable ValidationInfo doValidate() {
    if (jList.getSelectedIndex() < 0) {
      return new ValidationInfo("Sélectionnez un commit");
    }
    return null;
  }

  @UIEffect
  public @Nullable ICommitOfManagedBranch getSelectedCommit() {
    int idx = jList.getSelectedIndex();
    if (idx < 0 || idx >= commits.length()) {
      return null;
    }
    return commits.get(idx);
  }
}
