package com.virtuslab.gitmachete.frontend.actions.toolbar;

import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getNonHtmlString;
import static com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle.getString;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.vcs.VcsNotifier;
import git4idea.commands.Git;
import git4idea.commands.GitCommand;
import git4idea.commands.GitCommandResult;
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
import com.virtuslab.gitmachete.frontend.actions.dialogs.CreateCleanBranchDialog;
import com.virtuslab.gitmachete.frontend.resourcebundles.GitMacheteBundle;
import com.virtuslab.qual.async.ContinuesInBackground;
import com.virtuslab.qual.guieffect.UIThreadUnsafe;

@CustomLog
@ExtensionMethod(GitMacheteBundle.class)
public class CreateCleanBranchAction extends BaseGitMacheteRepositoryReadyAction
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

    presentation.setText(getString("action.GitMachete.CreateCleanBranchAction.text"));
    presentation.setDescription(
        getNonHtmlString("action.GitMachete.CreateCleanBranchAction.description"));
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

    val parentBranchName = nonRoot.getParent().getName();
    val commits = nonRoot.getUniqueCommits();
    val defaultName = branchName + "-clean";
    val project = gitRepository.getProject();

    val dialog = new CreateCleanBranchDialog(project, defaultName, commits);
    if (!dialog.showAndGet()) {
      return;
    }

    val newBranchName = dialog.getNewBranchName();
    val selectedCommits = dialog.getSelectedCommits();
    val taskTitle = getNonHtmlString(
        "action.GitMachete.CreateCleanBranchAction.task-title").fmt(newBranchName);

    new SideEffectingBackgroundable(project, taskTitle, "create-clean-branch") {
      @Override
      @UIThreadUnsafe
      public void doRun(ProgressIndicator indicator) {
        LOG.info("Creating clean branch '" + newBranchName + "' from '" + parentBranchName
            + "' with " + selectedCommits.length() + " cherry-picked commits");

        // 1. Fetch
        indicator.setText(getNonHtmlString("action.GitMachete.CreateCleanBranchAction.step.fetch"));
        runOrFail(new GitLineHandler(project, gitRepository.getRoot(), GitCommand.FETCH),
            "fetch", false);

        // 2. Checkout parent
        indicator.setText(
            getNonHtmlString("action.GitMachete.CreateCleanBranchAction.step.checkout-parent")
                .fmt(parentBranchName));
        if (!runOrFail(buildCheckout(parentBranchName), "checkout " + parentBranchName, true)) {
          return;
        }

        // 3. Pull (best effort, ignore failures)
        indicator.setText(getNonHtmlString("action.GitMachete.CreateCleanBranchAction.step.pull"));
        val pullHandler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.PULL);
        pullHandler.addParameters("--ff-only");
        Git.getInstance().runCommand(pullHandler);

        // 4. Checkout -b newBranchName
        indicator.setText(
            getNonHtmlString("action.GitMachete.CreateCleanBranchAction.step.create-branch")
                .fmt(newBranchName));
        val createHandler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.CHECKOUT);
        createHandler.addParameters("-b", newBranchName);
        if (!runOrFail(createHandler, "create branch " + newBranchName, true)) {
          return;
        }

        // 5. Cherry-pick (reverse to chronological order: oldest first)
        val orderedCommits = selectedCommits.reverse();
        for (int i = 0; i < orderedCommits.length(); i++) {
          val commit = orderedCommits.get(i);
          val idx = i + 1;
          val total = orderedCommits.length();
          indicator.setText(getNonHtmlString("action.GitMachete.CreateCleanBranchAction.step.cherry-pick")
              .fmt(idx + "", total + "", commit.getShortHash()));

          val pickHandler = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.CHERRY_PICK);
          pickHandler.addParameters(commit.getHash());
          if (!runOrFail(pickHandler, "cherry-pick " + commit.getShortHash(), true)) {
            return;
          }
        }

        // 6. Success
        VcsNotifier.getInstance(project).notifySuccess(
            /* displayId */ null,
            /* title */ "",
            getString("action.GitMachete.CreateCleanBranchAction.notification.success.HTML")
                .fmt(newBranchName, orderedCommits.length() + ""));
      }

      private GitLineHandler buildCheckout(String branch) {
        val h = new GitLineHandler(project, gitRepository.getRoot(), GitCommand.CHECKOUT);
        h.addParameters(branch);
        return h;
      }

      private boolean runOrFail(GitLineHandler handler, String stepName, boolean notifyError) {
        GitCommandResult result = Git.getInstance().runCommand(handler);
        if (result.success()) {
          return true;
        }
        LOG.error("Step '" + stepName + "' failed: " + result.getErrorOutputAsJoinedString());
        if (notifyError) {
          val errorTitle = getNonHtmlString(
              "action.GitMachete.CreateCleanBranchAction.notification.error.title").fmt(stepName);
          ApplicationManager.getApplication().invokeLater(() -> VcsNotifier.getInstance(project)
              .notifyError(/* displayId */ null, errorTitle, result.getErrorOutputAsHtmlString()));
        }
        return false;
      }
    }.queue();
  }

  @Override
  public LambdaLogger log() {
    return LOG;
  }

}
