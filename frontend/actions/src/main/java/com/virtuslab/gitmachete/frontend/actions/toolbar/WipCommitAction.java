package com.virtuslab.gitmachete.frontend.actions.toolbar;

import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getNonHtmlString;
import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getString;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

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
public class WipCommitAction extends BaseGitMacheteRepositoryReadyAction
    implements
      IBranchNameProvider {

  private static final DateTimeFormatter WIP_TS = DateTimeFormatter.ofPattern("HH:mm:ss");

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
    if (branchName == null) {
      presentation.setVisible(false);
      return;
    }
    presentation.setText(getString("action.GitMachete.WipCommitAction.text"));
    presentation.setDescription(
        getNonHtmlString("action.GitMachete.WipCommitAction.description"));
  }

  @Override
  @ContinuesInBackground
  @UIEffect
  public void actionPerformed(AnActionEvent anActionEvent) {
    val gitRepository = getSelectedGitRepository(anActionEvent);
    val branchName = getNameOfBranchUnderAction(anActionEvent);
    if (gitRepository == null || branchName == null) {
      return;
    }

    val project = gitRepository.getProject();
    val taskTitle = getNonHtmlString("action.GitMachete.WipCommitAction.task-title");

    new SideEffectingBackgroundable(project, taskTitle, "wip-commit") {
      @Override
      @UIThreadUnsafe
      public void doRun(ProgressIndicator indicator) {
        // 1. git add -A (stage everything)
        val addHandler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.ADD);
        addHandler.addParameters("-A");
        val addResult = Git.getInstance().runCommand(addHandler);
        if (!addResult.success()) {
          LOG.error("git add -A failed: " + addResult.getErrorOutputAsJoinedString());
          VcsNotifier.getInstance(project).notifyError(
              /* displayId */ null,
              getNonHtmlString("action.GitMachete.WipCommitAction.notification.error.title"),
              addResult.getErrorOutputAsHtmlString());
          return;
        }

        // 2. git commit -m "wip: HH:mm:ss" --no-verify --allow-empty
        val ts = LocalDateTime.now().format(WIP_TS);
        val message = "wip: " + ts;
        val commitHandler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.COMMIT);
        commitHandler.addParameters("-m", message, "--no-verify", "--allow-empty");
        val commitResult = Git.getInstance().runCommand(commitHandler);

        if (commitResult.success()) {
          VcsNotifier.getInstance(project).notifySuccess(
              /* displayId */ null,
              /* title */ "",
              getString("action.GitMachete.WipCommitAction.notification.success.HTML").fmt(message));
        } else {
          LOG.error("wip commit failed: " + commitResult.getErrorOutputAsJoinedString());
          VcsNotifier.getInstance(project).notifyError(
              /* displayId */ null,
              getNonHtmlString("action.GitMachete.WipCommitAction.notification.error.title"),
              commitResult.getErrorOutputAsHtmlString());
        }
      }
    }.queue();
  }

  @Override
  public LambdaLogger log() {
    return LOG;
  }
}
