package com.virtuslab.gitmachete.frontend.actions.dialogs;

import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getString;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.ArrayList;

import javax.swing.JComponent;
import javax.swing.JPanel;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.ValidationInfo;
import com.intellij.ui.CheckBoxList;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import io.vavr.collection.List;
import lombok.experimental.ExtensionMethod;
import lombok.val;
import org.checkerframework.checker.guieffect.qual.UIEffect;
import org.checkerframework.checker.nullness.qual.Nullable;

import com.virtuslab.gitmachete.backend.api.ICommitOfManagedBranch;
import com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle;

@ExtensionMethod(GitMacheteBundle.class)
public final class CreateCleanBranchDialog extends DialogWrapper {

  private final List<ICommitOfManagedBranch> commits;
  private final CheckBoxList<ICommitOfManagedBranch> checkBoxList;
  private final JBTextField newBranchNameField;

  @UIEffect
  public CreateCleanBranchDialog(Project project, String defaultBranchName,
      List<ICommitOfManagedBranch> commits) {
    super(project);
    this.commits = commits;
    this.checkBoxList = new CheckBoxList<>();
    this.newBranchNameField = new JBTextField(defaultBranchName);

    for (val c : commits) {
      checkBoxList.addItem(c, c.getShortHash() + "  " + c.getShortMessage(), /* checked */ true);
    }

    setTitle(getString("action.GitMachete.CreateCleanBranchAction.dialog.title"));
    setOKButtonText(getString("action.GitMachete.CreateCleanBranchAction.dialog.ok"));
    init();
  }

  @Override
  @UIEffect
  protected @Nullable JComponent createCenterPanel() {
    val panel = new JPanel(new BorderLayout());
    panel.setPreferredSize(new Dimension(600, 400));

    val scroll = new JBScrollPane(checkBoxList);
    scroll.setPreferredSize(new Dimension(580, 320));

    val form = FormBuilder.createFormBuilder()
        .addLabeledComponent(getString("action.GitMachete.CreateCleanBranchAction.dialog.label.new-branch"),
            newBranchNameField)
        .addLabeledComponent(getString("action.GitMachete.CreateCleanBranchAction.dialog.label.commits"),
            scroll, /* topInset */ 1, /* labelOnTop */ true)
        .getPanel();

    panel.add(form, BorderLayout.CENTER);
    return panel;
  }

  @Override
  @UIEffect
  protected @Nullable ValidationInfo doValidate() {
    val name = newBranchNameField.getText().trim();
    if (name.isEmpty()) {
      return new ValidationInfo(
          getString("action.GitMachete.CreateCleanBranchAction.dialog.validation.empty-name"),
          newBranchNameField);
    }
    if (name.contains(" ")) {
      return new ValidationInfo(
          getString("action.GitMachete.CreateCleanBranchAction.dialog.validation.invalid-name"),
          newBranchNameField);
    }
    if (getSelectedCommits().isEmpty()) {
      return new ValidationInfo(
          getString("action.GitMachete.CreateCleanBranchAction.dialog.validation.no-commits"));
    }
    return null;
  }

  @UIEffect
  public String getNewBranchName() {
    return newBranchNameField.getText().trim();
  }

  @UIEffect
  public List<ICommitOfManagedBranch> getSelectedCommits() {
    val selected = new ArrayList<ICommitOfManagedBranch>();
    for (int i = 0; i < commits.length(); i++) {
      if (checkBoxList.isItemSelected(i)) {
        selected.add(commits.get(i));
      }
    }
    return List.ofAll(selected);
  }
}
