package com.toapartysuppliesoptimizer.ui;

import com.toapartysuppliesoptimizer.model.AccountSharingType;
import com.toapartysuppliesoptimizer.model.BundleType;
import com.toapartysuppliesoptimizer.model.OptimizerPreferences;
import com.toapartysuppliesoptimizer.model.PlayerSupplyState;
import com.toapartysuppliesoptimizer.model.RaidInvocations;
import com.toapartysuppliesoptimizer.model.SupplyInvocation;
import com.toapartysuppliesoptimizer.solver.DropPlanGenerator;
import com.toapartysuppliesoptimizer.solver.OptimizationResult;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;
import java.util.function.LongPredicate;
import java.util.function.LongSupplier;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * Main RuneLite side panel for ToA Party Supplies Optimizer:
 * collapsible raid/strategy summaries keep Group Recommendation and Party Supplies front-and-center,
 * with inline decimal-friendly Spirit roll & Pouch editors on every party member card.
 */
public class ToaPartySuppliesOptimizerPanel extends PluginPanel
{
	private static final Color AMBER = new Color(0xF1, 0xC4, 0x0F);

	private final Consumer<RaidInvocations> onInvocationsOverride;
	private final IntConsumer onSpiritPassOverride;
	private final LongConsumer onToggleShareable;
	private final Consumer<PlayerSupplyState> onUpsertTeammate;
	private final LongConsumer onRemoveTeammate;
	private final LongPredicate isEditableMember;
	private final LongSupplier localMemberIdSupplier;
	private final Consumer<InlineMemberEditorPanel.OverrideSubmission> onApplyManualOverride;
	private final BiConsumer<Long, BundleType> onQuickLockBundle;

	private boolean updatingInvocationsUi = false;
	private int lastSpiritPass = 1;
	private boolean invocationsExpanded = false;
	private boolean strategyExpanded = false;

	// Inline editor state preserved across live PartyData ticks so typing is never interrupted
	private Long expandedMemberId = null;
	private InlineMemberEditorPanel activeInlineEditor = null;
	private List<PlayerSupplyState> lastMembers = Collections.emptyList();

	// Context controls
	private final JButton spirit1Btn;
	private final JButton spirit2Btn;
	private final JButton invocationsToggleBtn;
	private final JPanel invocationsBody;
	private final JSpinner raidLevelSpinner;
	private final JLabel partyStatusLabel;
	private final JComboBox<SupplyInvocation> supplyInvocationCombo;
	private final JCheckBox dehydrationCheck;
	private final JCheckBox onADietCheck;
	private final JCheckBox overlyDrainingCheck;

	// Dynamic sections
	private final JPanel recommendationCard;
	private final JPanel partyListCard;
	private final JButton strategyToggleBtn;
	private final PreferenceControlsPanel preferenceControlsPanel;

	private RaidInvocations lastInvocations = RaidInvocations.DEFAULT;
	private OptimizerPreferences lastPreferences;

	public ToaPartySuppliesOptimizerPanel(
		OptimizerPreferences initialPrefs,
		Consumer<OptimizerPreferences> onPreferencesChanged,
		Consumer<RaidInvocations> onInvocationsOverride,
		IntConsumer onSpiritPassOverride,
		LongConsumer onToggleShareable,
		Consumer<PlayerSupplyState> onUpsertTeammate,
		LongConsumer onRemoveTeammate,
		LongPredicate isEditableMember,
		LongSupplier localMemberIdSupplier,
		Consumer<InlineMemberEditorPanel.OverrideSubmission> onApplyManualOverride,
		BiConsumer<Long, BundleType> onQuickLockBundle
	)
	{
		super(true);
		this.onInvocationsOverride = onInvocationsOverride;
		this.onSpiritPassOverride = onSpiritPassOverride;
		this.onToggleShareable = onToggleShareable;
		this.onUpsertTeammate = onUpsertTeammate;
		this.onRemoveTeammate = onRemoveTeammate;
		this.isEditableMember = isEditableMember;
		this.localMemberIdSupplier = localMemberIdSupplier;
		this.onApplyManualOverride = onApplyManualOverride;
		this.onQuickLockBundle = onQuickLockBundle;
		this.lastPreferences = initialPrefs == null
			? OptimizerPreferences.forPreset(OptimizerPreferences.Preset.BALANCED)
			: initialPrefs;

		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

		// Header
		JLabel header = new JLabel("ToA Party Supplies Optimizer");
		header.setFont(FontManager.getRunescapeBoldFont());
		header.setForeground(Color.WHITE);
		header.setAlignmentX(LEFT_ALIGNMENT);
		add(header);

		partyStatusLabel = new JLabel("Solo / Waiting for RuneLite Party");
		partyStatusLabel.setFont(FontManager.getRunescapeSmallFont());
		partyStatusLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		partyStatusLabel.setAlignmentX(LEFT_ALIGNMENT);
		add(partyStatusLabel);
		add(Box.createRigidArea(new Dimension(0, 6)));

		// Compact Spirit Pass + Collapsible Raid & Invocations Card
		JPanel contextCard = createEmptyCard();

		JPanel passRow = new JPanel(new GridLayout(1, 2, 4, 0));
		passRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		passRow.setAlignmentX(LEFT_ALIGNMENT);
		passRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));

		spirit1Btn = new JButton("Spirit #1");
		spirit2Btn = new JButton("Spirit #2");
		stylePassButton(spirit1Btn, true);
		stylePassButton(spirit2Btn, false);
		spirit1Btn.addActionListener(e -> onSpiritPassOverride.accept(1));
		spirit2Btn.addActionListener(e -> onSpiritPassOverride.accept(2));

		passRow.add(spirit1Btn);
		passRow.add(spirit2Btn);
		contextCard.add(passRow);
		contextCard.add(Box.createRigidArea(new Dimension(0, 4)));

		invocationsToggleBtn = createCollapsibleHeaderButton();
		contextCard.add(invocationsToggleBtn);

		invocationsBody = new JPanel();
		invocationsBody.setLayout(new BoxLayout(invocationsBody, BoxLayout.Y_AXIS));
		invocationsBody.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		invocationsBody.setAlignmentX(LEFT_ALIGNMENT);
		invocationsBody.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
		invocationsToggleBtn.addActionListener(e ->
		{
			invocationsExpanded = !invocationsExpanded;
			invocationsBody.setVisible(invocationsExpanded);
			updateInvocationsToggleLabel();
			revalidate();
			repaint();
		});

		JPanel rlRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
		rlRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		rlRow.setAlignmentX(LEFT_ALIGNMENT);

		JLabel rlLbl = new JLabel("Raid Level:");
		rlLbl.setFont(FontManager.getRunescapeBoldFont());
		rlLbl.setForeground(AMBER);

		raidLevelSpinner = new JSpinner(new SpinnerNumberModel(300, 0, 600, 5));
		raidLevelSpinner.setFont(FontManager.getRunescapeSmallFont());
		raidLevelSpinner.setPreferredSize(new Dimension(60, 22));
		raidLevelSpinner.addChangeListener(e -> emitInvocationOverride());

		rlRow.add(rlLbl);
		rlRow.add(raidLevelSpinner);
		invocationsBody.add(rlRow);

		supplyInvocationCombo = new JComboBox<>(SupplyInvocation.values());
		supplyInvocationCombo.setFont(FontManager.getRunescapeSmallFont());
		supplyInvocationCombo.setAlignmentX(LEFT_ALIGNMENT);
		supplyInvocationCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		supplyInvocationCombo.addActionListener(e -> emitInvocationOverride());
		invocationsBody.add(Box.createRigidArea(new Dimension(0, 4)));
		invocationsBody.add(supplyInvocationCombo);

		JPanel flagsPanel = new JPanel(new GridBagLayout());
		flagsPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		flagsPanel.setAlignmentX(LEFT_ALIGNMENT);
		GridBagConstraints gbc = new GridBagConstraints();
		gbc.anchor = GridBagConstraints.WEST;
		gbc.insets = new Insets(2, 0, 0, 4);

		dehydrationCheck = createFlagCheckbox("Dehydration");
		onADietCheck = createFlagCheckbox("On a Diet");
		overlyDrainingCheck = createFlagCheckbox("Overly Draining");

		gbc.gridx = 0;
		gbc.gridy = 0;
		flagsPanel.add(dehydrationCheck, gbc);
		gbc.gridx = 1;
		flagsPanel.add(onADietCheck, gbc);
		gbc.gridx = 0;
		gbc.gridy = 1;
		gbc.gridwidth = 2;
		flagsPanel.add(overlyDrainingCheck, gbc);
		invocationsBody.add(flagsPanel);

		invocationsBody.setVisible(invocationsExpanded);
		contextCard.add(invocationsBody);
		updateInvocationsToggleLabel();

		add(contextCard);
		add(Box.createRigidArea(new Dimension(0, 6)));

		// Group Recommendation Card
		recommendationCard = createCard("Group Recommendation");
		add(recommendationCard);
		add(Box.createRigidArea(new Dimension(0, 6)));

		// Party Supplies & Inline Spirit Rolls Card
		partyListCard = createCard("Party Supplies & Rolls");
		add(partyListCard);
		add(Box.createRigidArea(new Dimension(0, 6)));

		// Collapsible Strategy Preferences Card
		JPanel strategyCard = createEmptyCard();
		strategyToggleBtn = createCollapsibleHeaderButton();
		strategyCard.add(strategyToggleBtn);

		preferenceControlsPanel = new PreferenceControlsPanel(initialPrefs, prefs ->
		{
			lastPreferences = prefs;
			updateStrategyToggleLabel();
			if (onPreferencesChanged != null)
			{
				onPreferencesChanged.accept(prefs);
			}
		});
		strategyToggleBtn.addActionListener(e ->
		{
			strategyExpanded = !strategyExpanded;
			preferenceControlsPanel.setVisible(strategyExpanded);
			updateStrategyToggleLabel();
			revalidate();
			repaint();
		});
		preferenceControlsPanel.setAlignmentX(LEFT_ALIGNMENT);
		preferenceControlsPanel.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
		preferenceControlsPanel.setVisible(strategyExpanded);
		strategyCard.add(preferenceControlsPanel);
		updateStrategyToggleLabel();

		add(strategyCard);
	}

	public void syncPreferences(OptimizerPreferences prefs)
	{
		if (prefs != null)
		{
			lastPreferences = prefs;
			preferenceControlsPanel.applyPreferencesToControls(prefs);
			updateStrategyToggleLabel();
		}
	}

	public void updateState(
		boolean inParty,
		int spiritPass,
		RaidInvocations invocations,
		List<PlayerSupplyState> members,
		OptimizationResult result
	)
	{
		JScrollPane enclosingScroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
		final int savedScrollY = (enclosingScroll != null && enclosingScroll.getVerticalScrollBar() != null)
			? enclosingScroll.getVerticalScrollBar().getValue()
			: -1;

		// Preserve keyboard focus & caret when user is actively typing inside an inline editor
		Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
		final Component savedFocusInEditor = (activeInlineEditor != null && focusOwner != null
			&& SwingUtilities.isDescendingFrom(focusOwner, activeInlineEditor))
			? focusOwner
			: null;
		final int savedSelStart = (savedFocusInEditor instanceof JTextField)
			? ((JTextField) savedFocusInEditor).getSelectionStart()
			: -1;
		final int savedSelEnd = (savedFocusInEditor instanceof JTextField)
			? ((JTextField) savedFocusInEditor).getSelectionEnd()
			: -1;

		lastInvocations = invocations;
		lastSpiritPass = spiritPass;
		lastMembers = members == null ? Collections.emptyList() : members;

		partyStatusLabel.setText(inParty
			? String.format("RuneLite Party Active | %d member%s", lastMembers.size(), lastMembers.size() == 1 ? "" : "s")
			: "Solo mode (join RuneLite Party for Hub sync)");
		partyStatusLabel.setForeground(inParty ? BundleType.LIFE.getColor() : ColorScheme.LIGHT_GRAY_COLOR);

		stylePassButton(spirit1Btn, spiritPass == 1);
		stylePassButton(spirit2Btn, spiritPass == 2);

		updatingInvocationsUi = true;
		try
		{
			int clampedRl = Math.max(0, Math.min(600, invocations.getRaidLevel()));
			raidLevelSpinner.setValue(clampedRl);
			supplyInvocationCombo.setSelectedItem(invocations.getSupplyInvocation());
			dehydrationCheck.setSelected(invocations.isDehydration());
			onADietCheck.setSelected(invocations.isOnADiet());
			overlyDrainingCheck.setSelected(invocations.isOverlyDraining());
		}
		finally
		{
			updatingInvocationsUi = false;
		}
		updateInvocationsToggleLabel();

		// Close inline editor if that member left the party or Spirit pass changed
		if (expandedMemberId != null)
		{
			boolean stillPresent = lastMembers.stream().anyMatch(m -> m.getMemberId() == expandedMemberId);
			if (!stillPresent || (activeInlineEditor != null && activeInlineEditor.getSpiritPass() != spiritPass))
			{
				expandedMemberId = null;
				activeInlineEditor = null;
			}
		}

		renderRecommendationCard(spiritPass, invocations, lastMembers, result);
		renderPartyListCard(spiritPass, lastMembers);

		revalidate();
		repaint();

		if (savedFocusInEditor != null && activeInlineEditor != null
			&& SwingUtilities.isDescendingFrom(savedFocusInEditor, activeInlineEditor))
		{
			SwingUtilities.invokeLater(() ->
			{
				savedFocusInEditor.requestFocusInWindow();
				if (savedFocusInEditor instanceof JTextField && savedSelStart >= 0 && savedSelEnd >= 0)
				{
					SwingUtilities.invokeLater(() ->
					{
						JTextField tf = (JTextField) savedFocusInEditor;
						int len = tf.getText().length();
						tf.select(Math.min(savedSelStart, len), Math.min(savedSelEnd, len));
					});
				}
			});
		}

		if (savedScrollY >= 0 && enclosingScroll != null)
		{
			SwingUtilities.invokeLater(() ->
			{
				JScrollBar bar = enclosingScroll.getVerticalScrollBar();
				if (bar != null)
				{
					int maxPos = Math.max(0, bar.getMaximum() - bar.getVisibleAmount());
					bar.setValue(Math.min(savedScrollY, maxPos));
				}
			});
		}
	}

	private void renderRecommendationCard(
		int spiritPass,
		RaidInvocations invocations,
		List<PlayerSupplyState> members,
		OptimizationResult result
	)
	{
		recommendationCard.removeAll();

		JLabel title = new JLabel(spiritPass == 1
			? "Group Plan (Spirit #1 Lookahead)"
			: "Group Plan (Spirit #2 Final)");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);
		title.setAlignmentX(LEFT_ALIGNMENT);
		recommendationCard.add(title);

		if (result == null || result.isEmpty())
		{
			JLabel empty = wrappedSmallLabel("Open the Helpful Spirit or click Rolls on a teammate to enter Life, Chaos, and Power.");
			empty.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0));
			recommendationCard.add(empty);
			return;
		}

		OptimizationResult.CandidatePlan best = result.getBestPlan();

		boolean waiting = result.getScannedCount() < result.getTotalPartyCount();
		JLabel statusLbl = wrappedSmallLabel(waiting
			? String.format("Provisional: %d/%d scanned - %s", result.getScannedCount(), result.getTotalPartyCount(), best.getSummaryNote())
			: String.format("All %d scanned - %s", result.getScannedCount(), best.getSummaryNote()));
		statusLbl.setForeground(waiting ? AMBER : BundleType.LIFE.getColor());
		statusLbl.setBorder(BorderFactory.createEmptyBorder(4, 0, 6, 0));
		recommendationCard.add(statusLbl);

		Map<Long, BundleType> picks = best.getPicksByMemberId();
		for (PlayerSupplyState p : members)
		{
			BundleType pick = picks.get(p.getMemberId());
			if (pick == null)
			{
				continue;
			}
			JPanel row = new JPanel();
			row.setLayout(new BoxLayout(row, BoxLayout.Y_AXIS));
			row.setBackground(ColorScheme.DARK_GRAY_COLOR);
			row.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
			row.setAlignmentX(LEFT_ALIGNMENT);

			JLabel nameLbl = new JLabel(p.getDisplayName());
			nameLbl.setFont(FontManager.getRunescapeBoldFont());
			nameLbl.setForeground(Color.WHITE);
			nameLbl.setAlignmentX(LEFT_ALIGNMENT);

			String pickText = pick.getDisplayName().toUpperCase()
				+ (p.getClaimedBundle() != null ? " (Locked)" : "");
			JLabel pickBadge = new JLabel(pickText);
			pickBadge.setFont(FontManager.getRunescapeBoldFont());
			pickBadge.setForeground(pick.getColor());
			pickBadge.setAlignmentX(LEFT_ALIGNMENT);

			JLabel gainedLbl = wrappedSmallLabel(p.getOffer(pick).formatShort(false));
			gainedLbl.setForeground(ColorScheme.LIGHT_GRAY_COLOR);

			row.add(nameLbl);
			row.add(pickBadge);
			row.add(gainedLbl);

			recommendationCard.add(row);
			recommendationCard.add(Box.createRigidArea(new Dimension(0, 3)));
		}

		JLabel totalsLbl = wrappedHtmlLabel("<b>"
			+ (spiritPass == 1 ? "Expected Wardens Pool: " : "Final Wardens Pool: ")
			+ "</b>" + escapeHtml(best.getExpectedFinalSupplies().formatShort(true)));
		totalsLbl.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
		recommendationCard.add(totalsLbl);

		List<DropPlanGenerator.DropTransfer> drops = best.getDropPlan();
		if (drops != null && !drops.isEmpty())
		{
			JLabel dropHeader = new JLabel("Drop / Share Plan:");
			dropHeader.setFont(FontManager.getRunescapeBoldFont());
			dropHeader.setForeground(BundleType.POWER.getColor());
			dropHeader.setAlignmentX(LEFT_ALIGNMENT);
			recommendationCard.add(dropHeader);

			for (DropPlanGenerator.DropTransfer transfer : drops)
			{
				JLabel dLbl = wrappedSmallLabel("- " + transfer.formatInstruction());
				dLbl.setForeground(Color.WHITE);
				dLbl.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
				recommendationCard.add(dLbl);
			}
		}

		if (result.getRankedPlans().size() > 1)
		{
			JLabel altHeader = new JLabel("Runner-Up Options:");
			altHeader.setFont(FontManager.getRunescapeBoldFont());
			altHeader.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			altHeader.setAlignmentX(LEFT_ALIGNMENT);
			altHeader.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0));
			recommendationCard.add(altHeader);

			for (int i = 1; i < result.getRankedPlans().size(); i++)
			{
				OptimizationResult.CandidatePlan alt = result.getRankedPlans().get(i);
				StringBuilder combo = new StringBuilder();
				for (PlayerSupplyState p : members)
				{
					BundleType b = alt.getPicksByMemberId().get(p.getMemberId());
					if (b != null)
					{
						if (combo.length() > 0)
						{
							combo.append(" / ");
						}
						combo.append(b.getDisplayName());
					}
				}
				double scoreDelta = alt.getTotalScore() - best.getTotalScore();
				JLabel altLbl = wrappedSmallLabel(String.format("#%d %s (%.0f pts | %s)",
					i + 1, combo, scoreDelta, alt.getSummaryNote()));
				altLbl.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
				recommendationCard.add(altLbl);
			}
		}
	}

	private void renderPartyListCard(int spiritPass, List<PlayerSupplyState> members)
	{
		partyListCard.removeAll();

		JPanel headerRow = new JPanel(new BorderLayout(4, 0));
		headerRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		headerRow.setAlignmentX(LEFT_ALIGNMENT);
		headerRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));

		JLabel title = new JLabel("Party & Spirit Rolls");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);

		JButton addTeammateBtn = smallButton("+ Add");
		addTeammateBtn.setToolTipText("Add an extra teammate who isn't in your RuneLite Party");
		addTeammateBtn.addActionListener(e -> openTeammateEditor(null, false));

		headerRow.add(title, BorderLayout.WEST);
		headerRow.add(addTeammateBtn, BorderLayout.EAST);
		partyListCard.add(headerRow);

		if (members == null || members.isEmpty())
		{
			partyListCard.add(Box.createRigidArea(new Dimension(0, 4)));
			partyListCard.add(smallLabel("No players tracked yet."));
			return;
		}

		long localId = localMemberIdSupplier == null ? -1L : localMemberIdSupplier.getAsLong();

		for (PlayerSupplyState p : members)
		{
			boolean isLocal = p.getMemberId() == localId;
			boolean isManual = isEditableMember != null && isEditableMember.test(p.getMemberId());
			boolean isExpanded = expandedMemberId != null && expandedMemberId == p.getMemberId();

			JPanel row = new JPanel();
			row.setLayout(new BoxLayout(row, BoxLayout.Y_AXIS));
			row.setBackground(ColorScheme.DARK_GRAY_COLOR);
			row.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
			row.setAlignmentX(LEFT_ALIGNMENT);

			// Line 1: Full RSN + [Keris] + source badge
			StringBuilder nameText = new StringBuilder(p.getDisplayName());
			if (p.isHasSunKeris())
			{
				nameText.append(" [Keris]");
			}
			if (isManual)
			{
				nameText.append(" [Manual]");
			}
			else if (!isLocal && !p.isPluginSynced() && p.isHubPartySynced())
			{
				nameText.append(" [Hub]");
			}
			JLabel nameLbl = new JLabel(nameText.toString());
			nameLbl.setFont(FontManager.getRunescapeBoldFont());
			nameLbl.setForeground(Color.WHITE);
			nameLbl.setAlignmentX(LEFT_ALIGNMENT);
			if (!isLocal && !p.isPluginSynced() && p.isHubPartySynced())
			{
				nameLbl.setToolTipText("Live inventory & Sun Keris synced from Hub Party Panel");
			}
			row.add(nameLbl);

			// Line 2: Scan status + Account cycle + Rolls / Pouch inline toggle + Edit (manual)
			JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 2));
			actionRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
			actionRow.setAlignmentX(LEFT_ALIGNMENT);

			JLabel scanLbl = smallLabel(formatScanStatus(p, spiritPass));
			scanLbl.setForeground(scanStatusColor(p, spiritPass));
			actionRow.add(scanLbl);

			AccountSharingType acctType = p.getEffectiveAccountType();
			JButton shareToggle = compactButton(acctType.getShortLabel());
			if (acctType == AccountSharingType.GIM)
			{
				shareToggle.setForeground(new Color(0x5D, 0xAD, 0xE2));
			}
			else if (acctType == AccountSharingType.IRON)
			{
				shareToggle.setForeground(BundleType.CHAOS.getColor());
			}
			String gimNote = (acctType == AccountSharingType.GIM && p.getGimGroupName() != null && !p.getGimGroupName().isEmpty())
				? " [" + p.getGimGroupName() + "]"
				: "";
			shareToggle.setToolTipText("Account type: " + acctType.getDisplayName() + gimNote
				+ " (click to cycle Main -> GIM -> IM)");
			shareToggle.addActionListener(e -> onToggleShareable.accept(p.getMemberId()));
			actionRow.add(shareToggle);

			JButton rollsBtn = compactButton(isExpanded ? "Rolls ^" : "Rolls v");
			rollsBtn.setForeground(isExpanded ? Color.BLACK : BundleType.POWER.getColor());
			rollsBtn.setBackground(isExpanded ? BundleType.POWER.getColor() : ColorScheme.DARKER_GRAY_COLOR);
			rollsBtn.setToolTipText("Enter or edit Life, Chaos, Power rolls inline");
			rollsBtn.addActionListener(e -> toggleInlineEditor(p, isLocal, InlineMemberEditorPanel.TAB_LIFE));
			actionRow.add(rollsBtn);

			if (!isLocal)
			{
				JButton pouchBtn = compactButton("Pouch");
				pouchBtn.setForeground(AMBER);
				pouchBtn.setToolTipText("Enter or adjust closed Supply Pouch items for " + p.getDisplayName());
				pouchBtn.addActionListener(e -> openInlineEditorOnTab(p, false, InlineMemberEditorPanel.TAB_POUCH));
				actionRow.add(pouchBtn);
			}

			if (isManual)
			{
				JButton editBtn = compactButton("Edit");
				editBtn.setToolTipText("Rename, toggle Keris, edit brews/restores, or remove manual teammate");
				editBtn.addActionListener(e -> openTeammateEditor(p, true));
				actionRow.add(editBtn);
			}
			row.add(actionRow);

			// Line 3: Held supplies (clearly showing Hub Party live inventory + manual Pouch when present)
			String heldText = formatHeldLine(p, isLocal);
			JLabel suppliesLbl = wrappedSmallLabel(heldText);
			if (!isLocal && !p.isPluginSynced() && p.isHubPartySynced() && p.isHasSupplyBag() && p.getPouchSupplies().isEmpty())
			{
				suppliesLbl.setToolTipText("Supply Pouch detected; click Pouch to add items inside their closed pouch");
			}
			row.add(suppliesLbl);

			// Line 4: When scanned and collapsed, show 1-click quick lock pills (Auto / L / C / P)
			if (!isExpanded && p.hasScannedSpirit(spiritPass) && onQuickLockBundle != null)
			{
				JPanel quickLockRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 2));
				quickLockRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
				quickLockRow.setAlignmentX(LEFT_ALIGNMENT);

				JLabel lockLbl = smallLabel("Lock:");
				quickLockRow.add(lockLbl);

				BundleType locked = p.getClaimedBundle();
				quickLockRow.add(createQuickLockBtn(p.getMemberId(), "Auto", null, locked == null, Color.WHITE));
				for (BundleType bt : BundleType.values())
				{
					String shortTag = bt.getDisplayName().substring(0, 1);
					JButton lBtn = createQuickLockBtn(p.getMemberId(), shortTag, bt, locked == bt, bt.getColor());
					lBtn.setToolTipText("Lock " + bt.getDisplayName() + ": " + p.getOffer(bt).formatShort(false));
					quickLockRow.add(lBtn);
				}
				row.add(quickLockRow);
			}

			// Expanded Inline Editor embedded directly inside this card
			if (isExpanded)
			{
				if (activeInlineEditor == null
					|| activeInlineEditor.getMemberId() != p.getMemberId()
					|| activeInlineEditor.getSpiritPass() != spiritPass)
				{
					activeInlineEditor = createInlineEditor(p, isLocal, InlineMemberEditorPanel.TAB_LIFE);
				}
				row.add(Box.createRigidArea(new Dimension(0, 4)));
				row.add(activeInlineEditor);
			}

			partyListCard.add(Box.createRigidArea(new Dimension(0, 4)));
			partyListCard.add(row);
		}
	}

	private String formatHeldLine(PlayerSupplyState p, boolean isLocal)
	{
		if (!isLocal && !p.isInventorySynced() && !p.isPluginSynced() && !p.isHubPartySynced())
		{
			return "Held: Syncing...";
		}
		boolean showSplitPouch = !isLocal && !p.isPluginSynced() && !p.getPouchSupplies().isEmpty();
		if (showSplitPouch)
		{
			return "Inv: " + p.getInventorySupplies().formatShort(true)
				+ " | Pouch: " + p.getPouchSupplies().formatShort(false);
		}
		String base = "Held: " + p.getCurrentSupplies().formatShort(true);
		if (!isLocal && !p.isPluginSynced() && p.isHubPartySynced() && p.isHasSupplyBag())
		{
			return base + " (+Pouch)";
		}
		return base;
	}

	private JButton createQuickLockBtn(long memberId, String label, BundleType target, boolean active, Color accent)
	{
		JButton btn = compactButton(label);
		btn.setBackground(active ? accent : ColorScheme.DARKER_GRAY_COLOR);
		btn.setForeground(active ? Color.BLACK : ColorScheme.LIGHT_GRAY_COLOR);
		btn.addActionListener(e -> onQuickLockBundle.accept(memberId, target));
		return btn;
	}

	private void toggleInlineEditor(PlayerSupplyState member, boolean isLocal, String initialTab)
	{
		if (expandedMemberId != null && expandedMemberId == member.getMemberId())
		{
			expandedMemberId = null;
			activeInlineEditor = null;
		}
		else
		{
			expandedMemberId = member.getMemberId();
			activeInlineEditor = createInlineEditor(member, isLocal, initialTab);
		}
		renderPartyListCard(lastSpiritPass, lastMembers);
		revalidate();
		repaint();
	}

	private void openInlineEditorOnTab(PlayerSupplyState member, boolean isLocal, String tab)
	{
		if (expandedMemberId != null && expandedMemberId == member.getMemberId()
			&& activeInlineEditor != null && tab.equals(activeInlineEditor.getActiveTab()))
		{
			expandedMemberId = null;
			activeInlineEditor = null;
		}
		else
		{
			expandedMemberId = member.getMemberId();
			activeInlineEditor = createInlineEditor(member, isLocal, tab);
		}
		renderPartyListCard(lastSpiritPass, lastMembers);
		revalidate();
		repaint();
	}

	private InlineMemberEditorPanel createInlineEditor(PlayerSupplyState member, boolean isLocal, String initialTab)
	{
		return new InlineMemberEditorPanel(
			member,
			isLocal,
			lastSpiritPass,
			lastInvocations,
			initialTab,
			submission ->
			{
				if (onApplyManualOverride != null)
				{
					onApplyManualOverride.accept(submission);
				}
			},
			() ->
			{
				expandedMemberId = null;
				activeInlineEditor = null;
				renderPartyListCard(lastSpiritPass, lastMembers);
				revalidate();
				repaint();
			}
		);
	}

	private void updateInvocationsToggleLabel()
	{
		String prefix = invocationsExpanded ? "[-] " : "[+] ";
		StringBuilder sb = new StringBuilder(prefix);
		sb.append("RL ").append(lastInvocations.getRaidLevel());
		sb.append(" | ").append(shortSupplyInvo(lastInvocations.getSupplyInvocation()));
		if (lastInvocations.isDehydration())
		{
			sb.append(" | Dehy");
		}
		if (lastInvocations.isOnADiet())
		{
			sb.append(" | Diet");
		}
		if (lastInvocations.isOverlyDraining())
		{
			sb.append(" | OD");
		}
		invocationsToggleBtn.setText(sb.toString());
	}

	private void updateStrategyToggleLabel()
	{
		String prefix = strategyExpanded ? "[-] " : "[+] ";
		OptimizerPreferences prefs = lastPreferences == null
			? OptimizerPreferences.forPreset(OptimizerPreferences.Preset.BALANCED)
			: lastPreferences;
		String preset = prefs.getPreset().getDisplayName().replace(" (Meta)", "");
		strategyToggleBtn.setText(prefix + "Strategy: " + preset + " | " + prefs.getRiskStyle().getDisplayName());
	}

	private static String shortSupplyInvo(SupplyInvocation sup)
	{
		if (sup == null)
		{
			return "100% Sup";
		}
		switch (sup)
		{
			case NO_HELP_NEEDED:
				return "NHN";
			case NEED_LESS_HELP:
				return "Need Less";
			case NEED_SOME_HELP:
				return "Need Some";
			case NONE:
			default:
				return "100% Sup";
		}
	}

	private void openTeammateEditor(PlayerSupplyState existing, boolean allowDelete)
	{
		openTeammateEditorForPass(existing, allowDelete, lastSpiritPass);
	}

	private void openTeammateEditorForPass(PlayerSupplyState existing, boolean allowDelete, int targetPass)
	{
		TeammateEditorDialog.DialogOutcome outcome = TeammateEditorDialog.showDialog(
			this,
			existing,
			allowDelete,
			targetPass,
			lastInvocations
		);
		if (outcome.deleted && existing != null && onRemoveTeammate != null)
		{
			if (expandedMemberId != null && expandedMemberId == existing.getMemberId())
			{
				expandedMemberId = null;
				activeInlineEditor = null;
			}
			onRemoveTeammate.accept(existing.getMemberId());
		}
		else if (outcome.savedState != null && onUpsertTeammate != null)
		{
			onUpsertTeammate.accept(outcome.savedState);
		}
	}

	private String formatScanStatus(PlayerSupplyState p, int spiritPass)
	{
		if (p.getSpiritPass() == spiritPass && p.getClaimedBundle() != null)
		{
			return p.getClaimedBundle().getDisplayName();
		}
		if (p.hasScannedSpirit(spiritPass))
		{
			return "Scanned";
		}
		return "Waiting";
	}

	private Color scanStatusColor(PlayerSupplyState p, int spiritPass)
	{
		if (p.getSpiritPass() == spiritPass && p.getClaimedBundle() != null)
		{
			return p.getClaimedBundle().getColor();
		}
		if (p.hasScannedSpirit(spiritPass))
		{
			return BundleType.LIFE.getColor();
		}
		return AMBER;
	}

	private void emitInvocationOverride()
	{
		if (updatingInvocationsUi)
		{
			return;
		}
		SupplyInvocation sup = (SupplyInvocation) supplyInvocationCombo.getSelectedItem();
		int rl = ((Number) raidLevelSpinner.getValue()).intValue();
		RaidInvocations updated = lastInvocations.toBuilder()
			.raidLevel(rl)
			.supplyInvocation(sup == null ? SupplyInvocation.NONE : sup)
			.dehydration(dehydrationCheck.isSelected())
			.onADiet(onADietCheck.isSelected())
			.overlyDraining(overlyDrainingCheck.isSelected())
			.build();
		onInvocationsOverride.accept(updated);
	}

	private JCheckBox createFlagCheckbox(String text)
	{
		JCheckBox cb = new JCheckBox(text);
		cb.setFont(FontManager.getRunescapeSmallFont());
		cb.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		cb.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		cb.setFocusPainted(false);
		cb.addActionListener(e -> emitInvocationOverride());
		return cb;
	}

	private JButton createCollapsibleHeaderButton()
	{
		JButton btn = new JButton();
		btn.setFont(FontManager.getRunescapeSmallFont());
		btn.setForeground(AMBER);
		btn.setBackground(ColorScheme.DARK_GRAY_COLOR);
		btn.setHorizontalAlignment(SwingConstants.LEFT);
		btn.setMargin(new Insets(2, 6, 2, 6));
		btn.setFocusPainted(false);
		btn.setAlignmentX(LEFT_ALIGNMENT);
		btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
		return btn;
	}

	private JButton smallButton(String text)
	{
		JButton btn = new JButton(text);
		btn.setFont(FontManager.getRunescapeSmallFont());
		btn.setMargin(new Insets(2, 6, 2, 6));
		btn.setFocusPainted(false);
		return btn;
	}

	private JButton compactButton(String text)
	{
		JButton btn = new JButton(text);
		btn.setFont(FontManager.getRunescapeSmallFont());
		btn.setMargin(new Insets(1, 4, 1, 4));
		btn.setFocusPainted(false);
		return btn;
	}

	private void stylePassButton(JButton btn, boolean active)
	{
		btn.setFont(FontManager.getRunescapeSmallFont());
		btn.setMargin(new Insets(2, 6, 2, 6));
		btn.setFocusPainted(false);
		btn.setForeground(active ? Color.BLACK : Color.WHITE);
		btn.setBackground(active ? BundleType.POWER.getColor() : ColorScheme.DARK_GRAY_COLOR);
	}

	private JPanel createEmptyCard()
	{
		JPanel card = new JPanel();
		card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
		card.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		card.setAlignmentX(LEFT_ALIGNMENT);
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(ColorScheme.MEDIUM_GRAY_COLOR),
			BorderFactory.createEmptyBorder(6, 8, 6, 8)
		));
		return card;
	}

	private JPanel createCard(String title)
	{
		JPanel card = createEmptyCard();
		JLabel lbl = new JLabel(title);
		lbl.setFont(FontManager.getRunescapeBoldFont());
		lbl.setForeground(Color.WHITE);
		lbl.setAlignmentX(LEFT_ALIGNMENT);
		card.add(lbl);
		return card;
	}

	private JLabel smallLabel(String text)
	{
		JLabel lbl = new JLabel(text);
		lbl.setFont(FontManager.getRunescapeSmallFont());
		lbl.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		lbl.setAlignmentX(LEFT_ALIGNMENT);
		return lbl;
	}

	private JLabel wrappedSmallLabel(String plainText)
	{
		return wrappedHtmlLabel(escapeHtml(plainText));
	}

	private JLabel wrappedHtmlLabel(String htmlBody)
	{
		JLabel lbl = new JLabel("<html><body style='width: 170px'>" + htmlBody + "</body></html>");
		lbl.setFont(FontManager.getRunescapeSmallFont());
		lbl.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		lbl.setAlignmentX(LEFT_ALIGNMENT);
		return lbl;
	}

	private static String escapeHtml(String text)
	{
		if (text == null)
		{
			return "";
		}
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
