package com.virtuslab.gitmachete.frontend.actions.toolbar;

import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getNonHtmlString;
import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getString;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.ui.Messages;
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
public class FinalizeWipAction extends BaseGitMacheteRepositoryReadyAction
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
    presentation.setText(getString("action.GitMachete.FinalizeWipAction.text"));
    presentation.setDescription(
        getNonHtmlString("action.GitMachete.FinalizeWipAction.description"));
  }

  @Override
  @ContinuesInBackground
  @UIEffect
  public void actionPerformed(AnActionEvent anActionEvent) {
    val gitRepository = getSelectedGitRepository(anActionEvent);
    val branchName = getNameOfBranchUnderAction(anActionEvent);
    val managedBranch = getManagedBranchByName(anActionEvent, branchName);
    val nonRoot = managedBranch != null && managedBranch.isNonRoot()
        ? managedBranch.asNonRoot()
        : null;
    if (gitRepository == null || branchName == null || nonRoot == null) {
      return;
    }

    // Count consecutive "wip:*" commits at HEAD (uniqueCommits is HEAD-first)
    val commits = nonRoot.getUniqueCommits();
    int wipCount = 0;
    for (int i = 0; i < commits.length(); i++) {
      val msg = commits.get(i).getShortMessage();
      if (msg != null && msg.startsWith("wip:")) {
        wipCount++;
      } else {
        break;
      }
    }

    val project = gitRepository.getProject();

    if (wipCount == 0) {
      VcsNotifier.getInstance(project).notifyWarning(
          /* displayId */ null,
          getNonHtmlString("action.GitMachete.FinalizeWipAction.notification.no-wip.title"),
          getNonHtmlString("action.GitMachete.FinalizeWipAction.notification.no-wip.message"));
      return;
    }

    val finalMessage = Messages.showInputDialog(
        project,
        getNonHtmlString("action.GitMachete.FinalizeWipAction.dialog.label").fmt(wipCount + ""),
        getNonHtmlString("action.GitMachete.FinalizeWipAction.dialog.title"),
        Messages.getQuestionIcon());

    if (finalMessage == null || finalMessage.trim().isEmpty()) {
      return;
    }

    val count = wipCount;
    val taskTitle = getNonHtmlString("action.GitMachete.FinalizeWipAction.task-title");

    new SideEffectingBackgroundable(project, taskTitle, "finalize-wip") {
      @Override
      @UIThreadUnsafe
      public void doRun(ProgressIndicator indicator) {
        LOG.info("Finalizing " + count + " WIP commits into one with message: " + finalMessage);

        // 1. git reset --soft HEAD~<count>
        val resetHandler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.RESET);
        resetHandler.addParameters("--soft", "HEAD~" + count);
        val resetResult = Git.getInstance().runCommand(resetHandler);
        if (!resetResult.success()) {
          LOG.error("git reset --soft failed: " + resetResult.getErrorOutputAsJoinedString());
          ApplicationManager.getApplication().invokeLater(() -> VcsNotifier.getInstance(project)
              .notifyError(
                  /* displayId */ null,
                  getNonHtmlString("action.GitMachete.FinalizeWipAction.notification.error.title"),
                  resetResult.getErrorOutputAsHtmlString()));
          return;
        }

        // 2. git commit -m <finalMessage>
        val commitHandler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.COMMIT);
        commitHandler.addParameters("-m", finalMessage, "--allow-empty");
        val commitResult = Git.getInstance().runCommand(commitHandler);

        if (commitResult.success()) {
          VcsNotifier.getInstance(project).notifySuccess(
              /* displayId */ null,
              /* title */ "",
              getString("action.GitMachete.FinalizeWipAction.notification.success.HTML")
                  .fmt(count + ""));
        } else {
          LOG.error("commit failed: " + commitResult.getErrorOutputAsJoinedString());
          ApplicationManager.getApplication().invokeLater(() -> VcsNotifier.getInstance(project)
              .notifyError(
                  /* displayId */ null,
                  getNonHtmlString("action.GitMachete.FinalizeWipAction.notification.error.title"),
                  commitResult.getErrorOutputAsHtmlString()));
        }
      }
    }.queue();
  }

  @Override
  public LambdaLogger log() {
    return LOG;
  }
}
