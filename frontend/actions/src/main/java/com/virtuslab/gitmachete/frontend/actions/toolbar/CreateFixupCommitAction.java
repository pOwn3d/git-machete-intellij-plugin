package com.virtuslab.gitmachete.frontend.actions.toolbar;

import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getNonHtmlString;
import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getString;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.vcs.VcsNotifier;
import git4idea.commands.Git;
import git4idea.commands.GitCommand;
import git4idea.commands.GitLineHandler;
import kr.pe.kwonnam.slf4jlambda.LambdaLogger;
import lombok.CustomLog;
import lombok.experimental.ExtensionMethod;
import lombok.val;
import org.checkerframework.checker.guieffect.qual.UIEffect;
import org.checkerframework.checker.nullness.qual.Nullable;

import com.virtuslab.gitmachete.frontend.actions.backgroundables.SideEffectingBackgroundable;
import com.virtuslab.gitmachete.frontend.actions.base.BaseGitMacheteRepositoryReadyAction;
import com.virtuslab.gitmachete.frontend.actions.base.IBranchNameProvider;
import com.virtuslab.gitmachete.frontend.actions.dialogs.PickCommitDialog;
import com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle;
import com.virtuslab.qual.async.ContinuesInBackground;
import com.virtuslab.qual.guieffect.UIThreadUnsafe;

@CustomLog
@ExtensionMethod(GitMacheteBundle.class)
public class CreateFixupCommitAction extends BaseGitMacheteRepositoryReadyAction
    implements
      IBranchNameProvider {

  @Override
  protected boolean isSideEffecting() {
    return true;
  }

  @Override
  public @Nullable String getNameOfBranchUnderAction(AnActionEvent anActionEvent) {
    return getCurrentBranchNameIfManaged(anActionEvent);
  }

  @Override
  @UIEffect
  protected void onUpdate(AnActionEvent anActionEvent) {
    super.onUpdate(anActionEvent);
    val presentation = anActionEvent.getPresentation();
    if (!presentation.isVisible()) {
      return;
    }

    val branchName = getNameOfBranchUnderAction(anActionEvent);
    val managedBranch = getManagedBranchByName(anActionEvent, branchName);
    val nonRoot = managedBranch != null && managedBranch.isNonRoot()
        ? managedBranch.asNonRoot()
        : null;

    if (branchName == null || nonRoot == null
        || nonRoot.getUniqueCommits().length() < 1) {
      presentation.setVisible(false);
      return;
    }

    presentation.setText(getString("action.GitMachete.CreateFixupCommitAction.text"));
    presentation.setDescription(
        getNonHtmlString("action.GitMachete.CreateFixupCommitAction.description"));
  }

  @Override
  @ContinuesInBackground
  @UIEffect
  public void actionPerformed(AnActionEvent anActionEvent) {
    val branchName = getNameOfBranchUnderAction(anActionEvent);
    val managedBranch = getManagedBranchByName(anActionEvent, branchName);
    val nonRoot = managedBranch != null && managedBranch.isNonRoot()
        ? managedBranch.asNonRoot()
        : null;
    val gitRepository = getSelectedGitRepository(anActionEvent);
    if (branchName == null || nonRoot == null || gitRepository == null) {
      return;
    }

    val commits = nonRoot.getUniqueCommits();
    val project = gitRepository.getProject();

    val dialog = new PickCommitDialog(
        project,
        getNonHtmlString("action.GitMachete.CreateFixupCommitAction.dialog.title"),
        getNonHtmlString("action.GitMachete.CreateFixupCommitAction.dialog.header"),
        getNonHtmlString("action.GitMachete.CreateFixupCommitAction.dialog.ok"),
        commits);
    if (!dialog.showAndGet()) {
      return;
    }

    val target = dialog.getSelectedCommit();
    if (target == null) {
      return;
    }
    val targetHash = target.getHash();
    val targetShort = target.getShortHash();
    val taskTitle = getNonHtmlString(
        "action.GitMachete.CreateFixupCommitAction.task-title").fmt(targetShort);

    new SideEffectingBackgroundable(project, taskTitle, "fixup-commit") {
      @Override
      @UIThreadUnsafe
      public void doRun(ProgressIndicator indicator) {
        LOG.info("Creating fixup commit targeting " + targetHash);

        val handler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.COMMIT);
        handler.addParameters("--fixup=" + targetHash, "--no-verify");

        val result = Git.getInstance().runCommand(handler);

        if (result.success()) {
          VcsNotifier.getInstance(project).notifySuccess(
              /* displayId */ null,
              /* title */ "",
              getString("action.GitMachete.CreateFixupCommitAction.notification.success.HTML")
                  .fmt(targetShort));
        } else {
          LOG.error(result.getErrorOutputAsJoinedString());
          VcsNotifier.getInstance(project).notifyError(
              /* displayId */ null,
              getNonHtmlString("action.GitMachete.CreateFixupCommitAction.notification.error.title"),
              result.getErrorOutputAsHtmlString());
        }
      }
    }.queue();
  }

  @Override
  public LambdaLogger log() {
    return LOG;
  }
}
