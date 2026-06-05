package com.virtuslab.gitmachete.frontend.ui.impl.root;

import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import org.checkerframework.checker.guieffect.qual.UIEffect;

public class GitMacheteToolWindowFactory implements ToolWindowFactory, DumbAware {

  @Override
  public boolean shouldBeAvailable(Project project) {
    return true;
  }

  @Override
  @UIEffect
  public void createToolWindowContent(Project project, ToolWindow toolWindow) {
    GitMachetePanel panel = new GitMachetePanel(project);
    Content content = ContentFactory.getInstance().createContent(panel, "", false);
    toolWindow.getContentManager().addContent(content);
  }
}
