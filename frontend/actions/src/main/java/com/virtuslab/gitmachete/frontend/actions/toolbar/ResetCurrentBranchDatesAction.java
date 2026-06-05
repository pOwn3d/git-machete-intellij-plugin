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
import com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle;
import com.virtuslab.qual.async.ContinuesInBackground;
import com.virtuslab.qual.guieffect.UIThreadUnsafe;

@CustomLog
@ExtensionMethod(GitMacheteBundle.class)
public class ResetCurrentBranchDatesAction extends BaseGitMacheteRepositoryReadyAction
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
    val nonRootBranch = managedBranch != null && managedBranch.isNonRoot()
        ? managedBranch.asNonRoot()
        : null;

    if (branchName == null || nonRootBranch == null
        || nonRootBranch.getUniqueCommits().length() < 1) {
      presentation.setVisible(false);
      return;
    }

    presentation.setText(getString("action.GitMachete.ResetCurrentBranchDatesAction.text"));
    presentation.setDescription(
        getNonHtmlString("action.GitMachete.ResetCurrentBranchDatesAction.description"));
  }

  @Override
  @ContinuesInBackground
  @UIEffect
  public void actionPerformed(AnActionEvent anActionEvent) {
    val branchName = getNameOfBranchUnderAction(anActionEvent);
    val managedBranch = getManagedBranchByName(anActionEvent, branchName);
    val nonRootBranch = managedBranch != null && managedBranch.isNonRoot()
        ? managedBranch.asNonRoot()
        : null;
    val gitRepository = getSelectedGitRepository(anActionEvent);

    if (nonRootBranch == null || gitRepository == null || branchName == null) {
      return;
    }
    val parent = nonRootBranch.getForkPoint();
    if (parent == null) {
      return;
    }

    val project = gitRepository.getProject();
    val taskTitle = getNonHtmlString(
        "action.GitMachete.ResetCurrentBranchDatesAction.task-title").fmt(branchName);
    val parentHash = parent.getHash();

    new SideEffectingBackgroundable(project, taskTitle, "reset-dates") {
      @Override
      @UIThreadUnsafe
      public void doRun(ProgressIndicator indicator) {
        LOG.info("Resetting commit dates to now on '" + branchName + "' since " + parentHash);

        val handler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.REBASE);
        handler.addParameters(parentHash);
        handler.addParameters("-x");
        handler.addParameters("git commit --amend --no-edit --date=now --allow-empty");

        val result = Git.getInstance().runCommand(handler);

        if (result.success()) {
          VcsNotifier.getInstance(project).notifySuccess(
              /* displayId */ null,
              /* title */ "",
              getString("action.GitMachete.ResetCurrentBranchDatesAction.notification.success.HTML")
                  .fmt(branchName));
        } else {
          LOG.error(result.getErrorOutputAsJoinedString());
          VcsNotifier.getInstance(project).notifyError(
              /* displayId */ null,
              getString("action.GitMachete.ResetCurrentBranchDatesAction.notification.error.title"),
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
