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
import git4idea.repo.GitBranchTrackInfo;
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
public class SmartPushCurrentBranchAction extends BaseGitMacheteRepositoryReadyAction
    implements
      IBranchNameProvider {

  private static final DateTimeFormatter BACKUP_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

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
    presentation.setText(getString("action.GitMachete.SmartPushCurrentBranchAction.text"));
    presentation.setDescription(
        getNonHtmlString("action.GitMachete.SmartPushCurrentBranchAction.description"));
  }

  @Override
  @ContinuesInBackground
  @UIEffect
  public void actionPerformed(AnActionEvent anActionEvent) {
    val branchName = getNameOfBranchUnderAction(anActionEvent);
    val gitRepository = getSelectedGitRepository(anActionEvent);
    if (branchName == null || gitRepository == null) {
      return;
    }

    val project = gitRepository.getProject();
    val taskTitle = getNonHtmlString(
        "action.GitMachete.SmartPushCurrentBranchAction.task-title").fmt(branchName);

    new SideEffectingBackgroundable(project, taskTitle, "smart-push") {
      @Override
      @UIThreadUnsafe
      public void doRun(ProgressIndicator indicator) {
        val localBranch = gitRepository.getBranches().findLocalBranch(branchName);
        if (localBranch == null) {
          LOG.warn("Local branch '" + branchName + "' not found");
          return;
        }

        final @Nullable GitBranchTrackInfo trackInfo = gitRepository.getBranchTrackInfo(branchName);
        @Nullable String backupBranchName = null;

        if (trackInfo != null) {
          val remoteBranch = trackInfo.getRemoteBranch();
          val remoteBranchHash = gitRepository.getBranches().getHash(remoteBranch);
          if (remoteBranchHash != null) {
            val ts = LocalDateTime.now().format(BACKUP_TS);
            backupBranchName = branchName + "-backup-" + ts;

            val branchHandler = new GitLineHandler(
                project, gitRepository.getRoot(), GitCommand.BRANCH);
            branchHandler.addParameters(backupBranchName, remoteBranchHash.asString());
            val branchResult = Git.getInstance().runCommand(branchHandler);

            if (!branchResult.success()) {
              LOG.error("Failed to create backup branch: "
                  + branchResult.getErrorOutputAsJoinedString());
              VcsNotifier.getInstance(project).notifyError(
                  /* displayId */ null,
                  getString("action.GitMachete.SmartPushCurrentBranchAction.notification.backup-failed.title"),
                  branchResult.getErrorOutputAsHtmlString());
              return;
            }
            LOG.info("Backup branch created: " + backupBranchName);
          }
        }

        val pushHandler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.PUSH);
        pushHandler.addParameters("--force-with-lease");
        if (trackInfo == null) {
          pushHandler.addParameters("--set-upstream", "origin", branchName);
        }
        val pushResult = Git.getInstance().runCommand(pushHandler);

        if (pushResult.success()) {
          val successMessage = backupBranchName != null
              ? getString("action.GitMachete.SmartPushCurrentBranchAction.notification.success-with-backup.HTML")
                  .fmt(branchName, backupBranchName)
              : getString("action.GitMachete.SmartPushCurrentBranchAction.notification.success.HTML")
                  .fmt(branchName);
          VcsNotifier.getInstance(project).notifySuccess(
              /* displayId */ null,
              /* title */ "",
              successMessage);
        } else {
          LOG.error(pushResult.getErrorOutputAsJoinedString());
          VcsNotifier.getInstance(project).notifyError(
              /* displayId */ null,
              getString("action.GitMachete.SmartPushCurrentBranchAction.notification.error.title"),
              pushResult.getErrorOutputAsHtmlString());
        }
      }
    }.queue();
  }

  @Override
  public LambdaLogger log() {
    return LOG;
  }
}
