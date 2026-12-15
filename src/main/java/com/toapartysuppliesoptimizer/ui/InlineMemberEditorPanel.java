package com.toapartysuppliesoptimizer.ui;

import com.toapartysuppliesoptimizer.model.BundleType;
import com.toapartysuppliesoptimizer.model.PlayerSupplyState;
import com.toapartysuppliesoptimizer.model.RaidInvocations;
import com.toapartysuppliesoptimizer.model.SupplyType;
import com.toapartysuppliesoptimizer.model.SupplyVector;
import com.toapartysuppliesoptimizer.solver.Spirit2DistributionModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import lombok.Value;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;

/**
 * Compact inline editor embedded directly inside a party member's card in the RuneLite side panel.
 * Supports whole-item decimal text input (e.g. {@code 0.5}, {@code 1}, {@code 2}) across
 * Life, Chaos, Power, and closed Supply Pouch supplies, plus 1-click bundle lock controls.
 */
public class InlineMemberEditorPanel extends JPanel
{
	private static final Color AMBER = new Color(0xF1, 0xC4, 0x0F);
	public static final String TAB_LIFE = "LIFE";
	public static final String TAB_CHAOS = "CHAOS";
	public static final String TAB_POWER = "POWER";
	public static final String TAB_POUCH = "POUCH";

	@Value
	public static class OverrideSubmission
	{
		long memberId;
		SupplyVector pouchSupplies;
		boolean updatePouch;
		int spiritPass;
		Map<BundleType, SupplyVector> offeredBundles;
		BundleType claimedBundle;
		boolean markScanned;
	}

	private final long memberId;
	private final boolean isLocalPlayer;
	private final int spiritPass;
	private final RaidInvocations invocations;
	private final Consumer<OverrideSubmission> onApply;
	private final Runnable onClose;

	private final CardLayout cardLayout = new CardLayout();
	private final JPanel tabCards = new JPanel(cardLayout);
	private final Map<String, JButton> tabButtons = new java.util.LinkedHashMap<>();
	private final Map<BundleType, JButton> lockButtons = new EnumMap<>(BundleType.class);
	private final List<JTextField> inputFields = new ArrayList<>();
	private JButton lockAutoBtn;
	private BundleType selectedLock;

	// Life fields
	private final SupplyInputField lifeAmbrosia;
	private final SupplyInputField lifeNectar;
	private final SupplyInputField lifeTears;
	private final SupplyInputField lifeScarab;
	private final SupplyInputField lifeSilk;

	// Chaos fields
	private final SupplyInputField chaosSalt;
	private final SupplyInputField chaosAmbrosia;
	private final SupplyInputField chaosAdren;
	private final SupplyInputField chaosNectar;
	private final SupplyInputField chaosTears;

	// Power fields
	private final SupplyInputField powerSalt;
	private final SupplyInputField powerAdren;

	// Pouch fields (remote Hub Party & manual members)
	private final SupplyInputField pouchSalt;
	private final SupplyInputField pouchAmbrosia;
	private final SupplyInputField pouchAdren;
	private final SupplyInputField pouchNectar;
	private final SupplyInputField pouchTears;
	private final SupplyInputField pouchScarab;
	private final SupplyInputField pouchSilk;

	private final boolean hasScannedInitially;
	private boolean spiritFieldsTouched = false;
	private JButton applyBtn;
	private String activeTab = TAB_LIFE;

	public InlineMemberEditorPanel(
		PlayerSupplyState member,
		boolean isLocalPlayer,
		int spiritPass,
		RaidInvocations invocations,
		String initialTab,
		Consumer<OverrideSubmission> onApply,
		Runnable onClose
	)
	{
		this.memberId = member.getMemberId();
		this.isLocalPlayer = isLocalPlayer;
		this.spiritPass = spiritPass == 2 ? 2 : 1;
		this.invocations = invocations == null ? RaidInvocations.DEFAULT : invocations;
		this.onApply = onApply;
		this.onClose = onClose;
		this.selectedLock = (member.getSpiritPass() == this.spiritPass) ? member.getClaimedBundle() : null;

		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		setBackground(ColorScheme.DARKER_GRAY_COLOR);
		setAlignmentX(LEFT_ALIGNMENT);
		setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 0, 0, 0, ColorScheme.MEDIUM_GRAY_COLOR),
			BorderFactory.createEmptyBorder(6, 4, 4, 4)
		));

		Spirit2DistributionModel model = new Spirit2DistributionModel();
		Map<BundleType, SupplyVector> typical = model.typicalOffer(this.invocations);
		boolean hasScannedThisPass = member.hasScannedSpirit(this.spiritPass);
		this.hasScannedInitially = hasScannedThisPass;

		// Pre-seed Life & Power with typical rolls for the current invocations when un-scanned;
		// start Chaos at 0 so random Chaos items are never falsely assumed.
		SupplyVector initLife = hasScannedThisPass ? member.getOffer(BundleType.LIFE) : typical.get(BundleType.LIFE);
		SupplyVector initChaos = hasScannedThisPass ? member.getOffer(BundleType.CHAOS) : SupplyVector.EMPTY;
		SupplyVector initPower = hasScannedThisPass ? member.getOffer(BundleType.POWER) : typical.get(BundleType.POWER);
		SupplyVector initPouch = member.getPouchSupplies() == null ? SupplyVector.EMPTY : member.getPouchSupplies();

		// 1. Tab bar: Life | Chaos | Power | Pouch
		JPanel tabRow = new JPanel(new GridLayout(1, 4, 2, 0));
		tabRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		tabRow.setAlignmentX(LEFT_ALIGNMENT);
		tabRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

		addTabButton(tabRow, TAB_LIFE, "Life", BundleType.LIFE.getColor());
		addTabButton(tabRow, TAB_CHAOS, "Chaos", BundleType.CHAOS.getColor());
		addTabButton(tabRow, TAB_POWER, "Power", BundleType.POWER.getColor());
		addTabButton(tabRow, TAB_POUCH, "Pouch", AMBER);
		add(tabRow);
		add(Box.createRigidArea(new Dimension(0, 4)));

		// 2. Tab cards
		tabCards.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		tabCards.setAlignmentX(LEFT_ALIGNMENT);

		// Life card
		Runnable markSpiritTouched = () ->
		{
			spiritFieldsTouched = true;
			updateApplyButtonLabel();
		};
		lifeAmbrosia = registerInput(new SupplyInputField(SupplyType.AMBROSIA, initLife.get(SupplyType.AMBROSIA), markSpiritTouched, this::submitApply));
		lifeNectar = registerInput(new SupplyInputField(SupplyType.NECTAR, initLife.get(SupplyType.NECTAR), markSpiritTouched, this::submitApply));
		lifeTears = registerInput(new SupplyInputField(SupplyType.TEARS, initLife.get(SupplyType.TEARS), markSpiritTouched, this::submitApply));
		lifeScarab = registerInput(new SupplyInputField(SupplyType.SCARAB, initLife.get(SupplyType.SCARAB), markSpiritTouched, this::submitApply));
		lifeSilk = registerInput(new SupplyInputField(SupplyType.SILK, initLife.get(SupplyType.SILK), markSpiritTouched, this::submitApply));

		JPanel lifePanel = createFieldGrid();
		addFieldRow(lifePanel, 0, "Ambrosia", lifeAmbrosia);
		addFieldRow(lifePanel, 1, "Nectar", lifeNectar);
		addFieldRow(lifePanel, 2, "Tears", lifeTears);
		addFieldRow(lifePanel, 3, "Scarab", lifeScarab);
		addFieldRow(lifePanel, 4, "Silk", lifeSilk);
		tabCards.add(wrapTop(lifePanel), TAB_LIFE);

		// Chaos card
		chaosSalt = registerInput(new SupplyInputField(SupplyType.SALT, initChaos.get(SupplyType.SALT), markSpiritTouched, this::submitApply));
		chaosAmbrosia = registerInput(new SupplyInputField(SupplyType.AMBROSIA, initChaos.get(SupplyType.AMBROSIA), markSpiritTouched, this::submitApply));
		chaosAdren = registerInput(new SupplyInputField(SupplyType.ADRENALINE, initChaos.get(SupplyType.ADRENALINE), markSpiritTouched, this::submitApply));
		chaosNectar = registerInput(new SupplyInputField(SupplyType.NECTAR, initChaos.get(SupplyType.NECTAR), markSpiritTouched, this::submitApply));
		chaosTears = registerInput(new SupplyInputField(SupplyType.TEARS, initChaos.get(SupplyType.TEARS), markSpiritTouched, this::submitApply));

		JPanel chaosPanel = createFieldGrid();
		addFieldRow(chaosPanel, 0, "Salt", chaosSalt);
		addFieldRow(chaosPanel, 1, "Ambrosia", chaosAmbrosia);
		addFieldRow(chaosPanel, 2, "Adren", chaosAdren);
		addFieldRow(chaosPanel, 3, "Nectar", chaosNectar);
		addFieldRow(chaosPanel, 4, "Tears", chaosTears);
		tabCards.add(wrapTop(chaosPanel), TAB_CHAOS);

		// Power card
		powerSalt = registerInput(new SupplyInputField(SupplyType.SALT, initPower.get(SupplyType.SALT), markSpiritTouched, this::submitApply));
		powerAdren = registerInput(new SupplyInputField(SupplyType.ADRENALINE, initPower.get(SupplyType.ADRENALINE), markSpiritTouched, this::submitApply));

		JPanel powerPanel = createFieldGrid();
		addFieldRow(powerPanel, 0, "Salt", powerSalt);
		addFieldRow(powerPanel, 1, "Adren", powerAdren);
		tabCards.add(wrapTop(powerPanel), TAB_POWER);

		// Pouch card
		pouchSalt = registerInput(new SupplyInputField(SupplyType.SALT, initPouch.get(SupplyType.SALT), null, this::submitApply));
		pouchAmbrosia = registerInput(new SupplyInputField(SupplyType.AMBROSIA, initPouch.get(SupplyType.AMBROSIA), null, this::submitApply));
		pouchAdren = registerInput(new SupplyInputField(SupplyType.ADRENALINE, initPouch.get(SupplyType.ADRENALINE), null, this::submitApply));
		pouchNectar = registerInput(new SupplyInputField(SupplyType.NECTAR, initPouch.get(SupplyType.NECTAR), null, this::submitApply));
		pouchTears = registerInput(new SupplyInputField(SupplyType.TEARS, initPouch.get(SupplyType.TEARS), null, this::submitApply));
		pouchScarab = registerInput(new SupplyInputField(SupplyType.SCARAB, initPouch.get(SupplyType.SCARAB), null, this::submitApply));
		pouchSilk = registerInput(new SupplyInputField(SupplyType.SILK, initPouch.get(SupplyType.SILK), null, this::submitApply));

		JPanel pouchCard = new JPanel();
		pouchCard.setLayout(new BoxLayout(pouchCard, BoxLayout.Y_AXIS));
		pouchCard.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		if (isLocalPlayer)
		{
			JLabel note = new JLabel("<html><body style='width: 160px'>Your Supply Pouch is tracked automatically. Use Life/Chaos/Power tabs to test rolls.</body></html>");
			note.setFont(FontManager.getRunescapeSmallFont());
			note.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			note.setAlignmentX(LEFT_ALIGNMENT);
			pouchCard.add(note);
		}
		else
		{
			JPanel pouchHelpers = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
			pouchHelpers.setBackground(ColorScheme.DARKER_GRAY_COLOR);
			pouchHelpers.setAlignmentX(LEFT_ALIGNMENT);

			JButton addLifeBtn = tinyButton("+L");
			addLifeBtn.setForeground(BundleType.LIFE.getColor());
			addLifeBtn.setToolTipText("Add current Life tab items into Pouch (handy after Spirit #1)");
			addLifeBtn.addActionListener(e -> addBundleIntoPouch(readLifeVector()));

			JButton addChaosBtn = tinyButton("+C");
			addChaosBtn.setForeground(BundleType.CHAOS.getColor());
			addChaosBtn.setToolTipText("Add current Chaos tab items into Pouch");
			addChaosBtn.addActionListener(e -> addBundleIntoPouch(readChaosVector()));

			JButton addPowerBtn = tinyButton("+P");
			addPowerBtn.setForeground(BundleType.POWER.getColor());
			addPowerBtn.setToolTipText("Add current Power tab items into Pouch");
			addPowerBtn.addActionListener(e -> addBundleIntoPouch(readPowerVector()));

			JButton zeroPouchBtn = tinyButton("Zero");
			zeroPouchBtn.setToolTipText("Clear all Pouch supplies to 0");
			zeroPouchBtn.addActionListener(e -> setPouchVector(SupplyVector.EMPTY));

			pouchHelpers.add(addLifeBtn);
			pouchHelpers.add(addChaosBtn);
			pouchHelpers.add(addPowerBtn);
			pouchHelpers.add(zeroPouchBtn);
			pouchCard.add(pouchHelpers);
			pouchCard.add(Box.createRigidArea(new Dimension(0, 4)));

			JPanel pouchGrid = createFieldGrid();
			addFieldRow(pouchGrid, 0, "Salt", pouchSalt);
			addFieldRow(pouchGrid, 1, "Ambrosia", pouchAmbrosia);
			addFieldRow(pouchGrid, 2, "Adren", pouchAdren);
			addFieldRow(pouchGrid, 3, "Nectar", pouchNectar);
			addFieldRow(pouchGrid, 4, "Tears", pouchTears);
			addFieldRow(pouchGrid, 5, "Scarab", pouchScarab);
			addFieldRow(pouchGrid, 6, "Silk", pouchSilk);
			pouchCard.add(pouchGrid);
		}
		tabCards.add(wrapTop(pouchCard), TAB_POUCH);

		add(tabCards);
		add(Box.createRigidArea(new Dimension(0, 5)));

		// 3. Pick Lock row: Auto | L | C | P
		JPanel lockRow = new JPanel(new GridLayout(1, 4, 2, 0));
		lockRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		lockRow.setAlignmentX(LEFT_ALIGNMENT);
		lockRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));

		lockAutoBtn = tinyButton("Auto");
		lockAutoBtn.setToolTipText("Let optimizer choose the best bundle for this player");
		lockAutoBtn.addActionListener(e -> selectLock(null));
		lockRow.add(lockAutoBtn);

		for (BundleType bt : BundleType.values())
		{
			JButton btn = tinyButton(bt.getDisplayName());
			btn.setToolTipText("Lock this player to " + bt.getDisplayName());
			btn.addActionListener(e -> selectLock(bt));
			lockButtons.put(bt, btn);
			lockRow.add(btn);
		}
		add(lockRow);
		add(Box.createRigidArea(new Dimension(0, 5)));

		// 4. Action row: Typical | Clear | Apply
		JPanel actionRow = new JPanel(new GridLayout(1, 3, 3, 0));
		actionRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		actionRow.setAlignmentX(LEFT_ALIGNMENT);
		actionRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

		JButton typicalBtn = tinyButton("Typical");
		typicalBtn.setToolTipText("Fill typical Life & Power rolls for active invocations");
		typicalBtn.addActionListener(e ->
		{
			Map<BundleType, SupplyVector> t = new Spirit2DistributionModel().typicalOffer(this.invocations);
			SupplyVector l = t.get(BundleType.LIFE);
			SupplyVector p = t.get(BundleType.POWER);
			lifeAmbrosia.setDoses(l.get(SupplyType.AMBROSIA));
			lifeNectar.setDoses(l.get(SupplyType.NECTAR));
			lifeTears.setDoses(l.get(SupplyType.TEARS));
			lifeScarab.setDoses(l.get(SupplyType.SCARAB));
			lifeSilk.setDoses(l.get(SupplyType.SILK));
			powerSalt.setDoses(p.get(SupplyType.SALT));
			powerAdren.setDoses(p.get(SupplyType.ADRENALINE));
			spiritFieldsTouched = true;
			updateApplyButtonLabel();
		});

		JButton clearBtn = tinyButton("Clear");
		clearBtn.setToolTipText("Clear Spirit rolls back to Waiting (keeps Pouch)");
		clearBtn.addActionListener(e -> submitClear());

		applyBtn = tinyButton("Apply");
		applyBtn.setFont(FontManager.getRunescapeBoldFont());
		applyBtn.setBackground(BundleType.LIFE.getColor());
		applyBtn.setForeground(Color.BLACK);
		applyBtn.setToolTipText("Apply Pouch & Spirit rolls and update plan (or press Enter)");
		applyBtn.addActionListener(e -> submitApply());

		actionRow.add(typicalBtn);
		actionRow.add(clearBtn);
		actionRow.add(applyBtn);
		add(actionRow);

		JLabel hint = new JLabel("Items (decimals ok: 0.5, 1.5)");
		hint.setFont(FontManager.getRunescapeSmallFont());
		hint.setForeground(ColorScheme.MEDIUM_GRAY_COLOR);
		hint.setAlignmentX(LEFT_ALIGNMENT);
		hint.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
		add(hint);

		selectLock(selectedLock);
		selectTab(initialTab != null && tabButtons.containsKey(initialTab) ? initialTab : TAB_LIFE);
	}

	public long getMemberId()
	{
		return memberId;
	}

	public int getSpiritPass()
	{
		return spiritPass;
	}

	public String getActiveTab()
	{
		return activeTab;
	}

	/**
	 * Returns whichever input text field inside this editor currently holds Swing focus, or {@code null}.
	 */
	public JTextField findFocusedField()
	{
		for (JTextField field : inputFields)
		{
			if (field.isFocusOwner())
			{
				return field;
			}
		}
		return null;
	}

	private SupplyInputField registerInput(SupplyInputField field)
	{
		inputFields.add(field.getTextField());
		return field;
	}

	private void addTabButton(JPanel container, String key, String label, Color accent)
	{
		JButton btn = tinyButton(label);
		btn.putClientProperty("accent", accent);
		btn.addActionListener(e -> selectTab(key));
		tabButtons.put(key, btn);
		container.add(btn);
	}

	private void selectTab(String key)
	{
		activeTab = key;
		cardLayout.show(tabCards, key);
		for (Map.Entry<String, JButton> e : tabButtons.entrySet())
		{
			boolean active = e.getKey().equals(key);
			JButton btn = e.getValue();
			Color accent = (Color) btn.getClientProperty("accent");
			btn.setBackground(active ? accent : ColorScheme.DARK_GRAY_COLOR);
			btn.setForeground(active ? Color.BLACK : Color.WHITE);
		}
		updateApplyButtonLabel();
		revalidate();
		repaint();
	}

	private void selectLock(BundleType lock)
	{
		this.selectedLock = lock;
		if (lock != null)
		{
			spiritFieldsTouched = true;
		}
		boolean isAuto = lock == null;
		lockAutoBtn.setBackground(isAuto ? Color.WHITE : ColorScheme.DARK_GRAY_COLOR);
		lockAutoBtn.setForeground(isAuto ? Color.BLACK : ColorScheme.LIGHT_GRAY_COLOR);
		for (Map.Entry<BundleType, JButton> e : lockButtons.entrySet())
		{
			boolean active = e.getKey() == lock;
			JButton btn = e.getValue();
			btn.setBackground(active ? e.getKey().getColor() : ColorScheme.DARK_GRAY_COLOR);
			btn.setForeground(active ? Color.BLACK : ColorScheme.LIGHT_GRAY_COLOR);
		}
		updateApplyButtonLabel();
	}

	private boolean shouldCommitSpiritRolls()
	{
		return hasScannedInitially
			|| spiritFieldsTouched
			|| selectedLock != null
			|| !TAB_POUCH.equals(activeTab);
	}

	private void updateApplyButtonLabel()
	{
		if (applyBtn == null)
		{
			return;
		}
		applyBtn.setText(shouldCommitSpiritRolls() ? "Apply" : "Save Pouch");
	}

	private void addBundleIntoPouch(SupplyVector bundle)
	{
		if (bundle == null || bundle.isEmpty())
		{
			return;
		}
		SupplyVector next = readPouchVector().add(bundle);
		setPouchVector(next);
	}

	private void setPouchVector(SupplyVector vec)
	{
		SupplyVector v = vec == null ? SupplyVector.EMPTY : vec;
		pouchSalt.setDoses(v.get(SupplyType.SALT));
		pouchAmbrosia.setDoses(v.get(SupplyType.AMBROSIA));
		pouchAdren.setDoses(v.get(SupplyType.ADRENALINE));
		pouchNectar.setDoses(v.get(SupplyType.NECTAR));
		pouchTears.setDoses(v.get(SupplyType.TEARS));
		pouchScarab.setDoses(v.get(SupplyType.SCARAB));
		pouchSilk.setDoses(v.get(SupplyType.SILK));
	}

	private SupplyVector readLifeVector()
	{
		return SupplyVector.builder()
			.add(SupplyType.AMBROSIA, lifeAmbrosia.getDoses())
			.add(SupplyType.NECTAR, lifeNectar.getDoses())
			.add(SupplyType.TEARS, lifeTears.getDoses())
			.add(SupplyType.SCARAB, lifeScarab.getDoses())
			.add(SupplyType.SILK, lifeSilk.getDoses())
			.build();
	}

	private SupplyVector readChaosVector()
	{
		return SupplyVector.builder()
			.add(SupplyType.SALT, chaosSalt.getDoses())
			.add(SupplyType.AMBROSIA, chaosAmbrosia.getDoses())
			.add(SupplyType.ADRENALINE, chaosAdren.getDoses())
			.add(SupplyType.NECTAR, chaosNectar.getDoses())
			.add(SupplyType.TEARS, chaosTears.getDoses())
			.build();
	}

	private SupplyVector readPowerVector()
	{
		return SupplyVector.builder()
			.add(SupplyType.SALT, powerSalt.getDoses())
			.add(SupplyType.ADRENALINE, powerAdren.getDoses())
			.build();
	}

	private SupplyVector readPouchVector()
	{
		return SupplyVector.builder()
			.add(SupplyType.SALT, pouchSalt.getDoses())
			.add(SupplyType.AMBROSIA, pouchAmbrosia.getDoses())
			.add(SupplyType.ADRENALINE, pouchAdren.getDoses())
			.add(SupplyType.NECTAR, pouchNectar.getDoses())
			.add(SupplyType.TEARS, pouchTears.getDoses())
			.add(SupplyType.SCARAB, pouchScarab.getDoses())
			.add(SupplyType.SILK, pouchSilk.getDoses())
			.build();
	}

	private void submitApply()
	{
		boolean commitRolls = shouldCommitSpiritRolls();
		Map<BundleType, SupplyVector> offers = commitRolls
			? PlayerSupplyState.bundleMap(readLifeVector(), readChaosVector(), readPowerVector())
			: Collections.emptyMap();
		SupplyVector pouch = isLocalPlayer ? SupplyVector.EMPTY : readPouchVector();
		if (onApply != null)
		{
			onApply.accept(new OverrideSubmission(
				memberId,
				pouch,
				!isLocalPlayer,
				spiritPass,
				offers,
				commitRolls ? selectedLock : null,
				commitRolls
			));
		}
		if (onClose != null)
		{
			onClose.run();
		}
	}

	private void submitClear()
	{
		SupplyVector pouch = isLocalPlayer ? SupplyVector.EMPTY : readPouchVector();
		if (onApply != null)
		{
			onApply.accept(new OverrideSubmission(
				memberId,
				pouch,
				!isLocalPlayer,
				spiritPass,
				Collections.emptyMap(),
				null,
				false
			));
		}
		if (onClose != null)
		{
			onClose.run();
		}
	}

	private static JPanel createFieldGrid()
	{
		JPanel grid = new JPanel(new GridBagLayout());
		grid.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		return grid;
	}

	private static JPanel wrapTop(JPanel inner)
	{
		JPanel wrapper = new JPanel(new BorderLayout());
		wrapper.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		wrapper.add(inner, BorderLayout.NORTH);
		return wrapper;
	}

	private static void addFieldRow(JPanel grid, int row, String label, SupplyInputField field)
	{
		GridBagConstraints gbc = new GridBagConstraints();
		gbc.gridy = row;
		gbc.insets = new Insets(1, 0, 1, 2);

		gbc.gridx = 0;
		gbc.weightx = 1.0;
		gbc.anchor = GridBagConstraints.WEST;
		gbc.fill = GridBagConstraints.HORIZONTAL;
		JLabel lbl = new JLabel(label);
		lbl.setFont(FontManager.getRunescapeSmallFont());
		lbl.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		grid.add(lbl, gbc);

		gbc.gridx = 1;
		gbc.weightx = 0.0;
		gbc.anchor = GridBagConstraints.EAST;
		gbc.fill = GridBagConstraints.NONE;
		grid.add(field, gbc);
	}

	private static JButton tinyButton(String text)
	{
		JButton btn = new JButton(text);
		btn.setFont(FontManager.getRunescapeSmallFont());
		btn.setMargin(new Insets(1, 3, 1, 3));
		btn.setFocusPainted(false);
		return btn;
	}

	/**
	 * Parses a human-entered whole-item count (e.g. {@code "2"}, {@code "0.5"}, {@code "1.5"}, {@code "1/2"})
	 * into exact internal doses for {@code type}.
	 */
	public static int parseItemsToDoses(String raw, SupplyType type)
	{
		if (raw == null || type == null)
		{
			return 0;
		}
		String s = raw.trim();
		if (s.isEmpty())
		{
			return 0;
		}
		try
		{
			double items;
			if (s.contains("/"))
			{
				String[] parts = s.split("\\s+");
				if (parts.length == 2)
				{
					items = Double.parseDouble(parts[0]) + parseFraction(parts[1]);
				}
				else
				{
					items = parseFraction(s);
				}
			}
			else
			{
				items = Double.parseDouble(s);
			}
			if (!Double.isFinite(items) || items <= 0.0)
			{
				return 0;
			}
			return Math.max(0, (int) Math.round(items * type.getDosesPerFullItem()));
		}
		catch (NumberFormatException ex)
		{
			return 0;
		}
	}

	private static double parseFraction(String frac)
	{
		String[] ab = frac.split("/");
		if (ab.length != 2)
		{
			return 0.0;
		}
		double num = Double.parseDouble(ab[0].trim());
		double den = Double.parseDouble(ab[1].trim());
		return den == 0.0 ? 0.0 : num / den;
	}

	/**
	 * Formats internal doses as a clean decimal whole-item string (e.g. {@code "0"}, {@code "2"}, {@code "0.5"}, {@code "1.25"}).
	 */
	public static String formatDosesAsItems(int doses, SupplyType type)
	{
		if (doses <= 0 || type == null)
		{
			return "0";
		}
		int perItem = type.getDosesPerFullItem();
		if (doses % perItem == 0)
		{
			return String.valueOf(doses / perItem);
		}
		double val = (double) doses / perItem;
		// Strip trailing zeros cleanly (e.g. 0.50 -> 0.5, 1.25 -> 1.25)
		String formatted = String.format(java.util.Locale.US, "%.2f", val);
		while (formatted.contains(".") && (formatted.endsWith("0") || formatted.endsWith(".")))
		{
			formatted = formatted.substring(0, formatted.length() - 1);
		}
		return formatted;
	}

	/**
	 * Compact {@code [-] [text] [+]} whole-item input supporting decimal entry and Shift-click single-dose nudges.
	 */
	private static final class SupplyInputField extends JPanel
	{
		private final SupplyType type;
		private final JTextField textField;
		private final Runnable onEdited;

		SupplyInputField(SupplyType type, int initialDoses, Runnable onEdited, Runnable onEnter)
		{
			this.type = type;
			this.onEdited = onEdited;
			setLayout(new FlowLayout(FlowLayout.RIGHT, 2, 0));
			setBackground(ColorScheme.DARKER_GRAY_COLOR);

			JButton minusBtn = stepButton("-");
			minusBtn.setToolTipText("Click: -1 item | Shift+Click: -1 dose");

			textField = new JTextField(formatDosesAsItems(initialDoses, type), 3);
			textField.setFont(FontManager.getRunescapeSmallFont());
			textField.setHorizontalAlignment(SwingConstants.CENTER);
			textField.setPreferredSize(new Dimension(38, 20));
			textField.setToolTipText(type.getDisplayName() + " (" + type.getDosesPerFullItem() + " doses/item; decimals like 0.5 ok)");
			textField.addFocusListener(new FocusAdapter()
			{
				private String valueOnFocus;

				@Override
				public void focusGained(FocusEvent e)
				{
					valueOnFocus = textField.getText();
					SwingUtilities.invokeLater(textField::selectAll);
				}

				@Override
				public void focusLost(FocusEvent e)
				{
					String normalized = formatDosesAsItems(getDoses(), type);
					textField.setText(normalized);
					if (onEdited != null && valueOnFocus != null && !valueOnFocus.equals(normalized))
					{
						onEdited.run();
					}
				}
			});
			textField.addActionListener(e ->
			{
				textField.setText(formatDosesAsItems(getDoses(), type));
				if (onEdited != null)
				{
					onEdited.run();
				}
				if (onEnter != null)
				{
					onEnter.run();
				}
			});

			JButton plusBtn = stepButton("+");
			plusBtn.setToolTipText("Click: +1 item | Shift+Click: +1 dose");

			minusBtn.addActionListener(e -> step(-1, e));
			plusBtn.addActionListener(e -> step(1, e));

			add(minusBtn);
			add(textField);
			add(plusBtn);
		}

		private void step(int direction, ActionEvent e)
		{
			boolean shift = (e.getModifiers() & ActionEvent.SHIFT_MASK) != 0;
			int deltaDoses = direction * (shift ? 1 : type.getDosesPerFullItem());
			int next = Math.max(0, getDoses() + deltaDoses);
			setDoses(next);
			if (onEdited != null)
			{
				onEdited.run();
			}
		}

		JTextField getTextField()
		{
			return textField;
		}

		int getDoses()
		{
			return parseItemsToDoses(textField.getText(), type);
		}

		void setDoses(int doses)
		{
			textField.setText(formatDosesAsItems(Math.max(0, doses), type));
		}

		private static JButton stepButton(String label)
		{
			JButton btn = new JButton(label);
			btn.setFont(FontManager.getRunescapeSmallFont());
			btn.setMargin(new Insets(0, 0, 0, 0));
			btn.setPreferredSize(new Dimension(20, 20));
			btn.setFocusPainted(false);
			return btn;
		}
	}
}
