package com.virtuslab.gitmachete.frontend.ui.impl.root;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.MouseInfo;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.event.AncestorEvent;

import com.intellij.ide.DataManager;
import com.intellij.openapi.actionSystem.ActionGroup;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.Presentation;
import com.intellij.openapi.actionSystem.Separator;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.SimpleToolWindowPanel;
import com.intellij.ui.AncestorListenerAdapter;
import com.intellij.ui.JBColor;
import com.intellij.ui.ScrollPaneFactory;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import lombok.CustomLog;
import lombok.experimental.ExtensionMethod;
import lombok.val;
import org.checkerframework.checker.guieffect.qual.UIEffect;
import org.checkerframework.checker.nullness.qual.NonNull;

import com.virtuslab.gitmachete.frontend.defs.ActionGroupIds;
import com.virtuslab.gitmachete.frontend.defs.ActionPlaces;
import com.virtuslab.gitmachete.frontend.ui.api.gitrepositoryselection.IGitRepositorySelectionProvider;
import com.virtuslab.gitmachete.frontend.ui.api.table.BaseEnhancedGraphTable;
import com.virtuslab.gitmachete.frontend.ui.impl.RediscoverSuggester;
import com.virtuslab.gitmachete.frontend.vfsutils.GitVfsUtils;
import com.virtuslab.qual.async.ContinuesInBackground;

@ExtensionMethod(GitVfsUtils.class)
@CustomLog
public final class GitMachetePanel extends SimpleToolWindowPanel {

  private final Project project;

  /**
   * Section labels for the toolbar — each separator produces a titled divider.
   * Order matches the separators declared in plugin.xml for the GitMachete.Toolbar group.
   * An empty string means "no title for this section" (first section has no header).
   */
  private static final @NonNull String[] SECTION_TITLES = {
      // Before first separator: no title for initial group
      "",
      // After 1st separator: remote ops
      "Remote",
      // After 2nd separator: current branch ops
      "Branche courante",
      // After 3rd separator: discover/help
      "Navigation",
  };

  @UIEffect
  public GitMachetePanel(Project project) {
    super(/* vertical */ false, /* borderless */ true);
    LOG.debug("Instantiating");
    this.project = project;

    val gitRepositorySelectionProvider = project.getService(IGitRepositorySelectionProvider.class);
    val selectionComponent = gitRepositorySelectionProvider.getSelectionComponent();
    val graphTable = getGraphTable();

    // This class is final, so the instance is `@Initialized` at this point.
    setToolbar(createIconWithLabelToolbar(graphTable));
    add(createShrinkingWrapper(selectionComponent), BorderLayout.NORTH);
    val contentScroll = ScrollPaneFactory.createScrollPane(graphTable);
    contentScroll.setBorder(JBUI.Borders.empty());
    // Unify backgrounds across viewport, table, and the surrounding tool window
    // so there's no visible "edge" between zones (was: tree bg darker than panel bg).
    val unifiedBg = UIUtil.getPanelBackground();
    contentScroll.setBackground(unifiedBg);
    contentScroll.getViewport().setBackground(unifiedBg);
    graphTable.setBackground(unifiedBg);
    setContent(contentScroll);

    // The following listener executes on each opening of the Git Machete tab.
    addAncestorListener(new AncestorListenerAdapter() {
      @Override
      @ContinuesInBackground
      public void ancestorAdded(AncestorEvent event) {
        val gitRepository = gitRepositorySelectionProvider.getSelectedGitRepository();
        if (gitRepository != null) {
          val macheteFilePath = gitRepository.getMacheteFilePath();
          Runnable queueDiscoverOperation = () -> graphTable.queueDiscover(macheteFilePath, () -> {});
          val rediscoverSuggester = new RediscoverSuggester(gitRepository, queueDiscoverOperation);
          graphTable.queueRepositoryUpdateAndModelRefresh(rediscoverSuggester::perform);
        }
      }
    });
  }

  public BaseEnhancedGraphTable getGraphTable() {
    return project.getService(BaseEnhancedGraphTable.class);
  }

  /**
   * Creates a vertical panel of horizontal icon+label rows, grouped by titled section dividers.
   * Each row uses a JPanel+MouseAdapter instead of JButton to bypass the L&F uppercase styling.
   * The panel is wrapped in a scroll pane anchored to the left side of the tool window.
   */
  @UIEffect
  private static JComponent createIconWithLabelToolbar(BaseEnhancedGraphTable graphTable) {
    val actionManager = ActionManager.getInstance();
    val toolbarActionGroup = (ActionGroup) actionManager.getAction(ActionGroupIds.TOOLBAR);

    val panel = new JPanel();
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    panel.setBorder(JBUI.Borders.empty(4, 2, 4, 2));
    // Transparent background — inherits tool window color
    panel.setOpaque(false);

    val children = toolbarActionGroup.getChildren(/* AnActionEvent */ null);
    int separatorIndex = 0;

    // Shared tracker — when a new row is entered, clears the previously-hovered one.
    // Catches stuck-hover situations when mouseExited is missed (fast moves, focus loss).
    val hoveredRow = new AtomicReference<JPanel>();

    for (val action : children) {
      if (action instanceof Separator) {
        // Emit section title for the NEXT group (index 1+)
        separatorIndex++;
        panel.add(Box.createVerticalStrut(JBUI.scale(6)));
        panel.add(createSectionDivider());
        if (separatorIndex < SECTION_TITLES.length && !SECTION_TITLES[separatorIndex].isEmpty()) {
          panel.add(createSectionTitle(SECTION_TITLES[separatorIndex]));
        }
        continue;
      }
      panel.add(createActionRow(action, graphTable, hoveredRow));
    }

    // Push content to top, occupy any leftover vertical space
    panel.add(Box.createVerticalGlue());

    val scroll = new JBScrollPane(panel);
    scroll.setBorder(JBUI.Borders.empty());
    scroll.setHorizontalScrollBarPolicy(JBScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    scroll.setVerticalScrollBarPolicy(JBScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
    // Minimum width to display icon + short label; user can resize the tool window wider
    scroll.setMinimumSize(new Dimension(JBUI.scale(140), 0));
    scroll.setPreferredSize(new Dimension(JBUI.scale(210), 0));
    scroll.setOpaque(false);
    scroll.getViewport().setOpaque(false);
    return scroll;
  }

  /**
   * Creates a single action row: [icon] [label text] — horizontal, left-aligned.
   * Uses a plain JPanel with MouseAdapter so the L&F never uppercases the label.
   */
  @UIEffect
  @SuppressWarnings({"removal", "nullness:argument"})
  private static JPanel createActionRow(AnAction action, BaseEnhancedGraphTable graphTable,
      AtomicReference<JPanel> hoveredRowRef) {
    val templatePresentation = action.getTemplatePresentation();
    Presentation presentation = templatePresentation.clone();
    // Capture template values BEFORE update() — many actions clear text when
    // their visibility conditions aren't met, and update() runs in a stub
    // DataContext where conditions often fail.
    val templateText = templatePresentation.getText();
    val templateIcon = templatePresentation.getIcon();
    val templateDescription = templatePresentation.getDescription();

    // Best-effort: populate dynamic state (enabled/disabled, icon) via action.update()
    try {
      val dc = DataManager.getInstance().getDataContext(graphTable);
      val updateEvent = AnActionEvent.createFromAnAction(action, /* inputEvent */ null,
          ActionPlaces.TOOLBAR, dc);
      action.update(updateEvent);
      presentation = updateEvent.getPresentation();
    } catch (Throwable t) {
      // fall back to template presentation silently
    }

    // Resolve label — prefer dynamic, fall back to template, then bundle key, then class name
    String rawText = presentation.getText();
    if (rawText == null || rawText.isEmpty()) {
      rawText = templateText;
    }
    if (rawText == null || rawText.isEmpty()) {
      rawText = lookupBundleText(action);
    }
    if (rawText == null || rawText.isEmpty()) {
      rawText = action.getClass().getSimpleName();
    }
    val label = stripPrefix(rawText);

    // Resolve icon — same fallback chain
    val dynamicIcon = presentation.getIcon();
    val icon = dynamicIcon != null ? dynamicIcon : templateIcon;

    // Description — same fallback chain
    val dynamicDescription = presentation.getDescription();
    val description = (dynamicDescription != null && !dynamicDescription.isEmpty())
        ? dynamicDescription
        : templateDescription;

    // --- Row container: BorderLayout (icon WEST, label CENTER auto-truncates) ---
    val row = new JPanel(new BorderLayout(JBUI.scale(6), 0));
    row.setOpaque(false);
    row.setAlignmentX(0.0f);
    row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    row.setBorder(JBUI.Borders.empty(2, 8, 2, 6));
    val rowHeight = JBUI.scale(24);
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, rowHeight));
    row.setPreferredSize(new Dimension(0, rowHeight));

    // Icon label (16x16 placeholder space even when no icon)
    val iconLabel = new JLabel();
    if (icon != null) {
      iconLabel.setIcon(icon);
    }
    iconLabel.setPreferredSize(new Dimension(JBUI.scale(16), JBUI.scale(16)));
    iconLabel.setVerticalAlignment(SwingConstants.CENTER);
    row.add(iconLabel, BorderLayout.WEST);

    // Text label — CENTER fills remaining width, JLabel truncates with "…"
    val textLabel = new JLabel(label);
    textLabel.setFont(UIUtil.getLabelFont().deriveFont(Font.PLAIN, JBUI.scaleFontSize(12.0f)));
    textLabel.setForeground(UIUtil.getLabelForeground());
    textLabel.setVerticalAlignment(SwingConstants.CENTER);
    textLabel.setHorizontalAlignment(SwingConstants.LEFT);
    row.add(textLabel, BorderLayout.CENTER);

    // Tooltip: prefer description, fallback to label
    val tooltip = (description != null && !description.isEmpty()) ? description : label;
    row.setToolTipText(tooltip);
    textLabel.setToolTipText(tooltip);
    iconLabel.setToolTipText(tooltip);

    // Hover effect — subtle background highlight matching Darcula hover color
    val hoverBg = JBColor.namedColor("ActionButton.hoverBackground",
        new JBColor(new Color(0, 0, 0, 30), new Color(255, 255, 255, 20)));

    // Mouse handling — Swing JLabels don't propagate to parents, so attach the
    // same listener to row + iconLabel + textLabel. A shared AtomicReference
    // tracks the currently-hovered row across the whole toolbar — when a new
    // row is entered, the previous one is cleared, avoiding stuck-hover bugs.
    val mouseHandler = new MouseAdapter() {
      @Override
      public void mouseEntered(MouseEvent e) {
        val previous = hoveredRowRef.getAndSet(row);
        if (previous != null && previous != row) {
          previous.setOpaque(false);
          previous.repaint();
        }
        row.setOpaque(true);
        row.setBackground(hoverBg);
        row.repaint();
      }

      @Override
      public void mouseExited(MouseEvent e) {
        // Use the live pointer position (not the stale event coords) to decide
        // if we truly left the row — handles fast movements and focus changes.
        try {
          val pointer = MouseInfo.getPointerInfo().getLocation();
          val rowOnScreen = row.getLocationOnScreen();
          val rowBounds = new Rectangle(rowOnScreen.x, rowOnScreen.y,
              row.getWidth(), row.getHeight());
          if (!rowBounds.contains(pointer)) {
            row.setOpaque(false);
            row.repaint();
            if (hoveredRowRef.get() == row) {
              hoveredRowRef.set(null);
            }
          }
        } catch (Throwable t) {
          // Defensive: clear unconditionally if anything goes wrong
          row.setOpaque(false);
          row.repaint();
          hoveredRowRef.compareAndSet(row, null);
        }
      }

      @Override
      public void mouseClicked(MouseEvent e) {
        if (e.getButton() == MouseEvent.BUTTON1) {
          try {
            val dc = DataManager.getInstance().getDataContext(graphTable);
            val clickEvent = AnActionEvent.createFromAnAction(action, /* inputEvent */ null,
                ActionPlaces.TOOLBAR, dc);
            action.actionPerformed(clickEvent);
          } catch (Throwable t) {
            LOG.warn("Could not perform action: " + action.getClass().getSimpleName(), t);
          }
        }
      }
    };

    row.addMouseListener(mouseHandler);
    iconLabel.addMouseListener(mouseHandler);
    textLabel.addMouseListener(mouseHandler);
    iconLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    textLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

    return row;
  }

  /**
   * Direct bundle lookup as a final fallback when both the dynamic and template
   * presentation fail to provide text (which happens for actions whose
   * onUpdate() short-circuits with setVisible(false) before setText()).
   */
  @UIEffect
  @SuppressWarnings({"i18nformatter:i18nformat.key.not.found", "i18nformatter"})
  private static @org.checkerframework.checker.nullness.qual.Nullable String lookupBundleText(AnAction action) {
    val actionId = ActionManager.getInstance().getId(action);
    if (actionId == null) {
      return null;
    }
    try {
      val bundle = ResourceBundle.getBundle("GitMacheteBundle");
      return bundle.getString("action." + actionId + ".text");
    } catch (MissingResourceException e) {
      return null;
    }
  }

  /** Thin horizontal rule used between sections. */
  @UIEffect
  private static JComponent createSectionDivider() {
    val divider = new JPanel();
    divider.setOpaque(false);
    divider.setMaximumSize(new Dimension(Integer.MAX_VALUE, JBUI.scale(1)));
    divider.setPreferredSize(new Dimension(0, JBUI.scale(1)));
    divider.setBorder(JBUI.Borders.customLine(
        JBColor.namedColor("Separator.separatorColor", JBColor.border()), 0, 0, 1, 0));
    divider.setAlignmentX(0.0f);
    return divider;
  }

  /** Small, muted uppercase category title above a section. */
  @UIEffect
  private static JComponent createSectionTitle(String title) {
    val label = new JLabel(title.toUpperCase());
    val mutedFg = JBColor.namedColor("Label.infoForeground",
        new JBColor(new Color(130, 130, 130), new Color(120, 120, 120)));
    label.setForeground(mutedFg);
    // Scale to ~10pt — intentionally smaller than action labels
    label.setFont(UIUtil.getLabelFont().deriveFont(Font.PLAIN, JBUI.scaleFontSize(10.0f)));
    label.setBorder(JBUI.Borders.empty(2, 8, 2, 4));
    label.setAlignmentX(0.0f);

    val wrapper = new JPanel(new BorderLayout());
    wrapper.setOpaque(false);
    wrapper.setAlignmentX(0.0f);
    wrapper.add(label, BorderLayout.WEST);
    // Critical: cap height so BoxLayout doesn't stretch this wrapper vertically
    val titleHeight = JBUI.scale(18);
    wrapper.setMaximumSize(new Dimension(Integer.MAX_VALUE, titleHeight));
    wrapper.setPreferredSize(new Dimension(0, titleHeight));
    return wrapper;
  }

  /**
   * Strips leading "Git Machete:" / "Git Machete :" / "Git Machete：" prefix (case-insensitive).
   * Also trims trailing ellipsis and mnemonic underscores for cleaner display.
   */
  private static String stripPrefix(String text) {
    // Remove "Git Machete: " prefix
    String result = text.replaceFirst("(?i)^Git\\s*Machete\\s*[:：]\\s*", "").trim();
    if (result.isEmpty()) {
      result = text.trim();
    }
    // Remove mnemonic underscores (e.g. "_Pull" -> "Pull")
    result = result.replace("_", "");
    // Unescape MessageFormat doubled apostrophes (e.g. "d''une" -> "d'une")
    // — bundle values use '' for MessageFormat; we display raw via JLabel.
    result = result.replace("''", "'");
    return result;
  }

  @UIEffect
  private static JComponent createShrinkingWrapper(JComponent component) {
    final JPanel wrapper = new JPanel(new BorderLayout());
    wrapper.add(component, BorderLayout.WEST);
    wrapper.add(Box.createHorizontalGlue(), BorderLayout.CENTER);
    return wrapper;
  }
}
