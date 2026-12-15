package com.toapartysuppliesoptimizer;

import com.google.inject.Provides;
import com.toapartysuppliesoptimizer.model.AccountSharingType;
import com.toapartysuppliesoptimizer.model.BundleType;
import com.toapartysuppliesoptimizer.model.OptimizerPreferences;
import com.toapartysuppliesoptimizer.model.PlayerSupplyState;
import com.toapartysuppliesoptimizer.model.RaidInvocations;
import com.toapartysuppliesoptimizer.model.SupplyType;
import com.toapartysuppliesoptimizer.model.SupplyVector;
import com.toapartysuppliesoptimizer.party.PartySupplyCoordinator;
import com.toapartysuppliesoptimizer.party.ToaInvocationsSyncMessage;
import com.toapartysuppliesoptimizer.party.ToaSpiritOfferMessage;
import com.toapartysuppliesoptimizer.party.ToaSupplyPouchMessage;
import com.toapartysuppliesoptimizer.party.ToaSyncRequestMessage;
import com.toapartysuppliesoptimizer.solver.GroupSupplySolver;
import com.toapartysuppliesoptimizer.solver.OptimizationResult;
import com.toapartysuppliesoptimizer.tracker.GroundDropTracker;
import com.toapartysuppliesoptimizer.tracker.HelpfulSpiritTracker;
import com.toapartysuppliesoptimizer.tracker.InvocationTracker;
import com.toapartysuppliesoptimizer.tracker.LocalSupplyTracker;
import com.toapartysuppliesoptimizer.tracker.PendingDropTracker;
import com.toapartysuppliesoptimizer.ui.GroundDropOverlay;
import com.toapartysuppliesoptimizer.ui.HelpfulSpiritOverlay;
import com.toapartysuppliesoptimizer.ui.InlineMemberEditorPanel;
import com.toapartysuppliesoptimizer.ui.InventorySupplyOverlay;
import com.toapartysuppliesoptimizer.ui.SupplyPouchOverlay;
import com.toapartysuppliesoptimizer.ui.ToaPartySuppliesOptimizerPanel;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.clan.ClanID;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.ClanChannelChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.SoundEffectID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PartyChanged;
import net.runelite.client.party.PartyDataService;
import net.runelite.client.party.PartyDataType;
import net.runelite.client.party.PartyMember;
import net.runelite.client.party.PartyService;
import net.runelite.client.party.WSClient;
import net.runelite.client.party.events.UserJoin;
import net.runelite.client.party.events.UserPart;
import net.runelite.client.party.messages.PartyData;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;

@Slf4j
@PluginDescriptor(
	name = "ToA Party Supplies Optimizer",
	description = "Optimizes Tombs of Amascut Helpful Spirit (Life, Chaos, Power) selections across a party with Spirit #1 lookahead and invocation awareness",
	tags = {"toa", "tombs", "amascut", "supply", "supplies", "helpful", "spirit", "party", "raids"}
)
public class ToaPartySuppliesOptimizerPlugin extends Plugin
{
	private static final int[] TOA_PARTY_NAME_VARCS = {
		VarClientID.TOA_CLIENT_NAME0,
		VarClientID.TOA_CLIENT_NAME1,
		VarClientID.TOA_CLIENT_NAME2,
		VarClientID.TOA_CLIENT_NAME3,
		VarClientID.TOA_CLIENT_NAME4,
		VarClientID.TOA_CLIENT_NAME5,
		VarClientID.TOA_CLIENT_NAME6,
		VarClientID.TOA_CLIENT_NAME7
	};

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private ToaPartySuppliesOptimizerConfig config;

	@Inject
	private PartyService partyService;

	@Inject
	private PartyDataService partyDataService;

	@Inject
	private WSClient wsClient;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private HelpfulSpiritOverlay spiritOverlay;

	@Inject
	private InventorySupplyOverlay inventorySupplyOverlay;

	@Inject
	private SupplyPouchOverlay supplyPouchOverlay;

	@Inject
	private GroundDropOverlay groundDropOverlay;

	private LocalSupplyTracker localSupplyTracker;
	private HelpfulSpiritTracker spiritTracker;
	private InvocationTracker invocationTracker;
	private PartySupplyCoordinator partyCoordinator;
	private PendingDropTracker pendingDropTracker;
	private GroundDropTracker groundDropTracker;
	private GroupSupplySolver solver;

	private ToaPartySuppliesOptimizerPanel panel;
	private NavigationButton navButton;

	private volatile OptimizerPreferences activePreferences;

	@Getter
	private volatile OptimizationResult latestResult;

	private final AtomicLong solveGeneration = new AtomicLong(0L);
	private final AtomicReference<Runnable> pendingSolveTask = new AtomicReference<>();
	private final AtomicBoolean solveWorkerActive = new AtomicBoolean(false);
	private final Object resultLock = new Object();
	private boolean wasInRaid = false;
	private int tickCounter = 0;
	private String lastSyncedLocalName = "";
	private SupplyVector lastBroadcastPouch = null;
	private AccountSharingType lastBroadcastAccountType = null;
	private String lastBroadcastGimGroup = null;
	private boolean lastBroadcastInRaid = false;
	private int lastBroadcastWorldId = -1;

	// Thread-safe snapshots of client state so Swing EDT & executor threads never touch client.* directly
	private volatile boolean running = false;
	private volatile boolean cachedInRaid = false;
	private volatile boolean cachedInNexus = false;
	private volatile int cachedWorldId = 0;
	private volatile String cachedLocalPlayerName = "You";
	private volatile Set<String> cachedRaidPlayerNames = Collections.emptySet();

	@Provides
	ToaPartySuppliesOptimizerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(ToaPartySuppliesOptimizerConfig.class);
	}

	@Override
	protected void startUp()
	{
		running = true;
		wasInRaid = false;
		tickCounter = 0;
		lastSyncedLocalName = "";
		resetLastBroadcastMeta();
		pendingSolveTask.set(null);
		resetLatestResult();
		cachedInRaid = false;
		cachedInNexus = false;
		cachedWorldId = 0;
		cachedLocalPlayerName = "You";
		cachedRaidPlayerNames = Collections.emptySet();
		localSupplyTracker = new LocalSupplyTracker(client);
		spiritTracker = new HelpfulSpiritTracker(client);
		invocationTracker = new InvocationTracker(client);
		partyCoordinator = new PartySupplyCoordinator(partyService);
		pendingDropTracker = new PendingDropTracker();
		groundDropTracker = new GroundDropTracker();
		solver = new GroupSupplySolver();
		activePreferences = preferencesFromConfig(config);

		wsClient.registerMessage(ToaSupplyPouchMessage.class);
		wsClient.registerMessage(ToaSpiritOfferMessage.class);
		wsClient.registerMessage(ToaInvocationsSyncMessage.class);
		wsClient.registerMessage(ToaSyncRequestMessage.class);

		// Subscribe to RuneLite's core PartyDataService (shared with Hub Party Panel)
		// so teammates without this plugin still sync their live inventory, worn gear (Sun Keris), and RSN.
		partyDataService.subscribe(
			this,
			PartyDataType.CHARACTER_NAME,
			PartyDataType.INV,
			PartyDataType.WORN
		);
		partyCoordinator.syncAllFromPartyMembers();

		panel = new ToaPartySuppliesOptimizerPanel(
			activePreferences,
			this::handlePanelPreferencesChanged,
			this::handleManualInvocationsOverride,
			this::handleManualSpiritPassOverride,
			this::handleToggleMemberShareable,
			this::handleUpsertTeammate,
			this::handleRemoveTeammate,
			this::isMemberEditable,
			this::getLocalMemberId,
			this::handleApplyManualOverride,
			this::handleQuickLockBundle
		);

		final BufferedImage icon = ImageUtil.loadImageResource(getClass(), "panel_icon.png");

		navButton = NavigationButton.builder()
			.tooltip("ToA Party Supplies Optimizer")
			.icon(icon)
			.priority(6)
			.panel(panel)
			.build();

		clientToolbar.addNavigation(navButton);
		overlayManager.add(spiritOverlay);
		overlayManager.add(inventorySupplyOverlay);
		overlayManager.add(supplyPouchOverlay);
		overlayManager.add(groundDropOverlay);

		clientThread.invokeLater(() ->
		{
			if (!running)
			{
				return;
			}
			partyCoordinator.syncAllFromPartyMembers();
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				refreshClientThreadCache();
				spiritTracker.syncClaimedVarbitFromClient();
				localSupplyTracker.refreshAll();
				invocationTracker.pollInvocationWidget();
				syncLocalInventory(true);
				partyCoordinator.broadcastSyncRequest();
				recomputeAndRefreshUi();
			}
			else if (partyCoordinator.isInParty())
			{
				partyCoordinator.broadcastSyncRequest();
				recomputeAndRefreshUi();
			}
		});
	}

	@Override
	protected void shutDown()
	{
		running = false;
		pendingSolveTask.set(null);
		resetLatestResult();
		wasInRaid = false;
		lastSyncedLocalName = "";
		resetLastBroadcastMeta();
		wsClient.unregisterMessage(ToaSupplyPouchMessage.class);
		wsClient.unregisterMessage(ToaSpiritOfferMessage.class);
		wsClient.unregisterMessage(ToaInvocationsSyncMessage.class);
		wsClient.unregisterMessage(ToaSyncRequestMessage.class);
		partyDataService.unsubscribe(
			this,
			PartyDataType.CHARACTER_NAME,
			PartyDataType.INV,
			PartyDataType.WORN
		);

		overlayManager.remove(spiritOverlay);
		overlayManager.remove(inventorySupplyOverlay);
		overlayManager.remove(supplyPouchOverlay);
		overlayManager.remove(groundDropOverlay);
		if (navButton != null)
		{
			clientToolbar.removeNavigation(navButton);
		}
		if (pendingDropTracker != null)
		{
			pendingDropTracker.clear();
		}
		if (groundDropTracker != null)
		{
			groundDropTracker.clear();
		}
		latestResult = null;
	}

	public List<GroundDropTracker.GroundDropMarker> getActiveGroundDropMarkers()
	{
		return groundDropTracker == null ? Collections.emptyList() : groundDropTracker.getActiveMarkers();
	}

	public boolean needsPouchOpenToSync()
	{
		return localSupplyTracker != null && localSupplyTracker.needsPouchOpenToSync();
	}

	public boolean hasPendingPouchWithdraws()
	{
		return pendingDropTracker != null && pendingDropTracker.hasPouchWithdraws();
	}

	public Map<SupplyType, PendingDropTracker.HighlightTask> getPendingInventoryDrops()
	{
		return pendingDropTracker == null ? Collections.emptyMap() : pendingDropTracker.getInventoryDrops();
	}

	public Map<SupplyType, PendingDropTracker.HighlightTask> getPendingPouchWithdraws()
	{
		return pendingDropTracker == null ? Collections.emptyMap() : pendingDropTracker.getPouchWithdraws();
	}

	public long getOverlayFrameTick()
	{
		return client == null ? 0L : client.getGameCycle();
	}

	public long getLocalMemberId()
	{
		return partyCoordinator == null ? PartySupplyCoordinator.SOLO_LOCAL_MEMBER_ID : partyCoordinator.getLocalMemberId();
	}

	public int getActiveSpiritPass()
	{
		return spiritTracker == null ? 1 : spiritTracker.getSpiritPass();
	}

	public RaidInvocations getActiveInvocations()
	{
		return invocationTracker == null ? RaidInvocations.DEFAULT : invocationTracker.getInvocations();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOADING)
		{
			groundDropTracker.clear();
		}
		else if (event.getGameState() == GameState.LOGGED_IN)
		{
			refreshClientThreadCache();
			spiritTracker.syncClaimedVarbitFromClient();
			localSupplyTracker.refreshAll();
			syncLocalInventory(true);
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onItemSpawned(ItemSpawned event)
	{
		if (groundDropTracker.onItemSpawned(event, spiritTracker.isInNexus()))
		{
			refreshGroundDrops(latestResult);
		}
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned event)
	{
		if (groundDropTracker.onItemDespawned(event))
		{
			refreshGroundDrops(latestResult);
			refreshPendingDrops(latestResult);
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		tickCounter++;
		Set<String> prevRaidNames = cachedRaidPlayerNames;
		refreshClientThreadCache();
		boolean raidRosterChanged = !prevRaidNames.equals(cachedRaidPlayerNames);

		boolean inRaid = cachedInRaid;
		if (!wasInRaid && inRaid)
		{
			// Entering a real ToA raid clears any sticky lobby Spirit pass override
			spiritTracker.clearManualPassOverride();
			syncLocalInventory(false);
			recomputeAndRefreshUi();
		}
		if (wasInRaid && !inRaid && client.getGameState() == GameState.LOGGED_IN)
		{
			// Left ToA raid (to Lobby, POH, GE, etc.) — reset raid-scoped trackers cleanly
			localSupplyTracker.resetRaid();
			spiritTracker.resetRaid();
			invocationTracker.resetForNewRaid();
			partyCoordinator.clearAllSpiritOffers();
			pendingDropTracker.clear();
			groundDropTracker.clear();
			resetLatestResult();
			syncLocalInventory(false);
			recomputeAndRefreshUi();
		}
		wasInRaid = inRaid;

		boolean changed = raidRosterChanged;
		if (inRaid)
		{
			if (spiritTracker.updateRegionProgress())
			{
				spiritTracker.consumePassAdvancedFlag();
				resetLatestResult();
				partyCoordinator.clearSpiritOffersBeforePass(spiritTracker.getSpiritPass());
				pendingDropTracker.clear();
				changed = true;
			}
			if (!cachedInNexus)
			{
				pendingDropTracker.clear();
				groundDropTracker.clear();
			}
			else if (pendingDropTracker.onGameTick())
			{
				refreshPendingDrops(latestResult);
			}
		}

		changed |= localSupplyTracker.onGameTick(event);
		String currentLocalName = cachedLocalPlayerName;
		if (!"You".equals(currentLocalName) && !currentLocalName.equals(lastSyncedLocalName))
		{
			localSupplyTracker.refreshAll();
			changed = true;
		}
		if (changed)
		{
			syncLocalInventory(false);
		}

		// Poll ToA Party Board / Active Invocations widget every 2 ticks
		if (tickCounter % 2 == 0 && invocationTracker.pollInvocationWidget())
		{
			partyCoordinator.broadcastInvocations(invocationTracker.getInvocations());
			changed = true;
		}

		if (changed)
		{
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		boolean changed = false;
		if (localSupplyTracker.onWidgetLoaded(event))
		{
			syncLocalInventory(false);
			changed = true;
		}
		if (spiritTracker.onWidgetLoaded(event))
		{
			if (spiritTracker.consumePassAdvancedFlag())
			{
				resetLatestResult();
				partyCoordinator.clearSpiritOffersBeforePass(spiritTracker.getSpiritPass());
				pendingDropTracker.clear();
			}
			if (spiritTracker.hasAllThreeOffers())
			{
				if (invocationTracker.inferFromBundlesIfUnknown(spiritTracker.getCurrentOffers()))
				{
					partyCoordinator.broadcastInvocations(invocationTracker.getInvocations());
				}
				syncLocalSpiritOffer(true);
			}
			changed = true;
		}
		if (changed)
		{
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		boolean changed = false;
		if (localSupplyTracker.onItemContainerChanged(event))
		{
			// Reconcile drop confirmations & pickups strictly on the client thread from the atomic snapshot
			LocalSupplyTracker.SupplySnapshot snap = localSupplyTracker.getSnapshot();
			if (cachedInNexus)
			{
				pendingDropTracker.reconcileLocalSupplies(snap.combined());
				refreshPendingDrops(latestResult);
			}
			syncLocalInventory(false);
			changed = true;
		}
		if (spiritTracker.onItemContainerChanged(event))
		{
			if (spiritTracker.hasAllThreeOffers())
			{
				if (invocationTracker.inferFromBundlesIfUnknown(spiritTracker.getCurrentOffers()))
				{
					partyCoordinator.broadcastInvocations(invocationTracker.getInvocations());
				}
				syncLocalSpiritOffer(true);
			}
			changed = true;
		}
		if (changed)
		{
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event)
	{
		boolean changed = localSupplyTracker.onMenuOptionClicked(event);
		if (changed)
		{
			syncLocalInventory(false);
		}
		if (spiritTracker.onMenuOptionClicked(event))
		{
			changed = true;
		}
		// Track drops in Nexus so inventory drop highlights clear immediately once dropped
		if (event.getWidget() != null
			&& "Drop".equalsIgnoreCase(event.getMenuOption())
			&& spiritTracker.isInNexus())
		{
			pendingDropTracker.recordDroppedItem(event.getWidget().getItemId());
			refreshPendingDrops(latestResult);
		}
		if (changed)
		{
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (!config.deprioritizeOtherBundles())
		{
			return;
		}
		MenuEntry entry = event.getMenuEntry();
		if (entry.getType() != MenuAction.CC_OP || !"Choose".equalsIgnoreCase(entry.getOption()))
		{
			return;
		}
		Widget widget = entry.getWidget();
		if (widget == null)
		{
			return;
		}
		BundleType actual = BundleType.bySelectWidgetId(widget.getId());
		if (actual == null)
		{
			return;
		}

		OptimizationResult res = latestResult;
		if (res == null || res.isEmpty()
			|| res.getSpiritPass() != getActiveSpiritPass()
			|| res.getScannedCount() < res.getTotalPartyCount())
		{
			return;
		}
		BundleType recommended = res.getRecommendedBundle(getLocalMemberId());
		if (recommended == null || actual == recommended)
		{
			return;
		}

		entry.setDeprioritized(true);
		client.getMenu()
			.createMenuEntry(-1)
			.setType(MenuAction.RUNELITE_WIDGET)
			.setOption("Supply Optimizer Info")
			.setTarget(entry.getTarget())
			.onClick(e ->
			{
				client.playSoundEffect(SoundEffectID.PILLORY_WRONG);
				client.addChatMessage(
					ChatMessageType.GAMEMESSAGE,
					"",
					"ToA Party Supplies Optimizer recommends " + recommended.getDisplayName()
						+ ". Right-click to choose another bundle anyway.",
					null
				);
			});
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		if (spiritTracker.onVarbitChanged(event))
		{
			BundleType claimed = spiritTracker.getClaimedBundleThisPass();
			if (claimed != null)
			{
				// Server confirmed Helpful Spirit claim (TOA_MIDRAIDLOOT_CLAIMED 0 -> >0):
				// seed claimed bundle into pouch cache (container 810 is not pushed until pouch is opened) and broadcast.
				SupplyVector offer = spiritTracker.getCurrentOffers().get(claimed);
				if (offer != null && !offer.isEmpty())
				{
					localSupplyTracker.seedClaimedBundleIntoPouch(offer);
				}
				syncLocalInventory(false);
				syncLocalSpiritOffer(true);
			}
			else if (!spiritTracker.hasAllThreeOffers())
			{
				// New Spirit pass started (Spirit #2) — clear stale Spirit #1 result & offers strictly < newPass
				spiritTracker.consumePassAdvancedFlag();
				resetLatestResult();
				partyCoordinator.clearSpiritOffersBeforePass(spiritTracker.getSpiritPass());
				pendingDropTracker.clear();
			}
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (localSupplyTracker.onChatMessage(event))
		{
			syncLocalInventory(false);
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!ToaPartySuppliesOptimizerConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		String key = event.getKey();
		if ("preset".equals(key))
		{
			activePreferences = OptimizerPreferences.forPreset(config.preset());
			SwingUtilities.invokeLater(() -> panel.syncPreferences(activePreferences));
			recomputeAndRefreshUi();
		}
		else if ("spirit1RiskStyle".equals(key) || "midRaidBurn".equals(key))
		{
			activePreferences = preferencesFromConfig(config);
			SwingUtilities.invokeLater(() -> panel.syncPreferences(activePreferences));
			recomputeAndRefreshUi();
		}
	}

	private static OptimizerPreferences preferencesFromConfig(ToaPartySuppliesOptimizerConfig cfg)
	{
		return OptimizerPreferences.forPreset(
			cfg.preset(),
			cfg.spirit1RiskStyle(),
			cfg.midRaidBurn()
		);
	}

	@Subscribe
	public void onClanChannelChanged(ClanChannelChanged event)
	{
		if (event.getClanId() == ClanID.GROUP_IRONMAN && client.getGameState() == GameState.LOGGED_IN)
		{
			syncLocalInventory(false);
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onPartyChanged(PartyChanged event)
	{
		resetLastBroadcastMeta();
		partyCoordinator.handlePartyChanged();
		partyCoordinator.syncAllFromPartyMembers();
		// Note: do NOT send UserSync / ToaSyncRequestMessage here — the WebSocket is not open yet,
		// and RuneLite's PartyService automatically sends UserSync when our own UserJoin arrives.
		clientThread.invokeLater(() ->
		{
			if (!running)
			{
				return;
			}
			localSupplyTracker.refreshAll();
			syncLocalInventory(false);
			recomputeAndRefreshUi();
		});
	}

	@Subscribe
	public void onPartyData(PartyData event)
	{
		if (event == null || partyCoordinator == null || event.getMemberId() == partyCoordinator.getLocalMemberId())
		{
			return;
		}
		// Skip unrelated PartyData ticks (coords, prayers, stats, energy, spec)
		if (event.getCharacterName() == null && event.getInv() == null && event.getWorn() == null)
		{
			return;
		}
		PartyMember member = partyService.getMemberById(event.getMemberId());
		if (partyCoordinator.handlePartyMemberData(member))
		{
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onUserJoin(UserJoin event)
	{
		partyCoordinator.handleMemberJoined(event.getMemberId());
		boolean isSelfJoin = event.getMemberId() == partyCoordinator.getLocalMemberId();
		if (isSelfJoin)
		{
			// WebSocket is now open and registered in the party: ask plugin teammates for ToA pouch/spirit/invo state
			// (PartyService itself already sends UserSync for PartyDataService).
			partyCoordinator.broadcastSyncRequest(false);
		}
		// Re-broadcast local ToA state so teammates see our pouch, account type, offers, and invocations
		clientThread.invokeLater(() ->
		{
			if (!running)
			{
				return;
			}
			syncLocalInventory(true);
			if (spiritTracker.hasAllThreeOffers())
			{
				syncLocalSpiritOffer(true);
			}
			if (invocationTracker.hasKnownInvocations())
			{
				partyCoordinator.broadcastInvocations(invocationTracker.getInvocations());
			}
			recomputeAndRefreshUi();
		});
	}

	@Subscribe
	public void onUserPart(UserPart event)
	{
		partyCoordinator.handleMemberLeft(event.getMemberId());
		recomputeAndRefreshUi();
	}

	@Subscribe
	public void onToaSupplyPouchMessage(ToaSupplyPouchMessage msg)
	{
		if (msg == null || msg.getMemberId() == partyCoordinator.getLocalMemberId())
		{
			return;
		}
		partyCoordinator.handlePouchMessage(msg);
		recomputeAndRefreshUi();
	}

	@Subscribe
	public void onToaSpiritOfferMessage(ToaSpiritOfferMessage msg)
	{
		if (msg == null || msg.getMemberId() == partyCoordinator.getLocalMemberId())
		{
			return;
		}
		partyCoordinator.handleSpiritOfferMessage(msg);
		recomputeAndRefreshUi();
	}

	@Subscribe
	public void onToaInvocationsSyncMessage(ToaInvocationsSyncMessage msg)
	{
		if (msg == null || msg.getMemberId() == partyCoordinator.getLocalMemberId())
		{
			return;
		}
		if (invocationTracker.applyPartySync(msg.toRaidInvocations()))
		{
			recomputeAndRefreshUi();
		}
	}

	@Subscribe
	public void onToaSyncRequestMessage(ToaSyncRequestMessage msg)
	{
		if (msg == null || msg.getMemberId() == partyCoordinator.getLocalMemberId())
		{
			return;
		}
		clientThread.invokeLater(() ->
		{
			if (!running || client.getGameState() != GameState.LOGGED_IN)
			{
				return;
			}
			refreshClientThreadCache();
			syncLocalInventory(true);
			if (spiritTracker.hasAllThreeOffers())
			{
				syncLocalSpiritOffer(true);
			}
			if (invocationTracker.hasKnownInvocations())
			{
				partyCoordinator.broadcastInvocations(invocationTracker.getInvocations());
			}
		});
	}

	private void handlePanelPreferencesChanged(OptimizerPreferences updated)
	{
		this.activePreferences = updated;
		recomputeAndRefreshUi();
	}

	private void handleManualInvocationsOverride(RaidInvocations manual)
	{
		invocationTracker.applyManualOverride(manual);
		partyCoordinator.broadcastInvocations(manual);
		recomputeAndRefreshUi();
	}

	private void handleManualSpiritPassOverride(int pass)
	{
		spiritTracker.setManualSpiritPass(pass);
		partyCoordinator.syncManualMembersSpiritPass(spiritTracker.getSpiritPass());
		clientThread.invokeLater(() ->
		{
			if (!running)
			{
				return;
			}
			if (spiritTracker.hasAllThreeOffers())
			{
				syncLocalSpiritOffer(true);
			}
			recomputeAndRefreshUi();
		});
	}

	private boolean isMemberEditable(long memberId)
	{
		return partyCoordinator != null && partyCoordinator.isManualMember(memberId);
	}

	private void handleUpsertTeammate(PlayerSupplyState edited)
	{
		if (edited == null)
		{
			return;
		}
		// Add or edit a manual teammate (e.g., teammate without plugin)
		partyCoordinator.upsertManualMember(edited);
		recomputeAndRefreshUi();
	}

	private void handleRemoveTeammate(long memberId)
	{
		partyCoordinator.removeManualMember(memberId);
		recomputeAndRefreshUi();
	}

	private void handleToggleMemberShareable(long memberId)
	{
		partyCoordinator.cycleMemberAccountType(memberId);
		recomputeAndRefreshUi();
	}

	private void handleApplyManualOverride(InlineMemberEditorPanel.OverrideSubmission submission)
	{
		if (submission == null || partyCoordinator == null)
		{
			return;
		}
		partyCoordinator.applyManualOverride(
			submission.getMemberId(),
			submission.getPouchSupplies(),
			submission.isUpdatePouch(),
			submission.getSpiritPass(),
			submission.getOfferedBundles(),
			submission.getClaimedBundle(),
			submission.isMarkScanned()
		);
		recomputeAndRefreshUi();
	}

	private void handleQuickLockBundle(long memberId, BundleType claimedBundle)
	{
		if (partyCoordinator == null)
		{
			return;
		}
		partyCoordinator.setQuickLockBundle(memberId, getActiveSpiritPass(), claimedBundle);
		recomputeAndRefreshUi();
	}

	private void resetLastBroadcastMeta()
	{
		lastBroadcastPouch = null;
		lastBroadcastAccountType = null;
		lastBroadcastGimGroup = null;
		lastBroadcastInRaid = false;
		lastBroadcastWorldId = -1;
	}

	/**
	 * Updates local supply state and broadcasts {@link ToaSupplyPouchMessage} ONLY when ToA-specific
	 * metadata not covered by RuneLite's {@code PartyDataService} changes (pouch contents, account type,
	 * GIM group, inRaid, or worldId) — or when {@code forceBroadcastPouch} is true on join/sync.
	 */
	private void syncLocalInventory(boolean forceBroadcastPouch)
	{
		String name = getLocalPlayerName();
		lastSyncedLocalName = name;
		LocalSupplyTracker.SupplySnapshot snap = localSupplyTracker.getSnapshot();
		AccountSharingType accountType = localSupplyTracker.detectAccountSharingType();
		String gimGroup = localSupplyTracker.detectGimGroupName();
		partyCoordinator.setLocalGimRoster(gimGroup, localSupplyTracker.detectGimGroupMemberNames());
		boolean inRaid = cachedInRaid;
		int worldId = cachedWorldId;

		boolean pouchMetaChanged = !Objects.equals(snap.getPouch(), lastBroadcastPouch)
			|| accountType != lastBroadcastAccountType
			|| !Objects.equals(gimGroup, lastBroadcastGimGroup)
			|| inRaid != lastBroadcastInRaid
			|| worldId != lastBroadcastWorldId;
		boolean shouldBroadcastPouch = forceBroadcastPouch || pouchMetaChanged;

		partyCoordinator.updateLocalInventory(
			name,
			accountType,
			gimGroup,
			localSupplyTracker.isHasSunKeris(),
			snap.getInventory(),
			snap.getPouch(),
			localSupplyTracker.isHasSupplyBag(),
			inRaid,
			worldId,
			shouldBroadcastPouch
		);

		if (shouldBroadcastPouch && partyCoordinator.isInParty())
		{
			lastBroadcastPouch = snap.getPouch();
			lastBroadcastAccountType = accountType;
			lastBroadcastGimGroup = gimGroup;
			lastBroadcastInRaid = inRaid;
			lastBroadcastWorldId = worldId;
		}
	}

	private void syncLocalSpiritOffer(boolean broadcast)
	{
		BundleType claimed = spiritTracker.getClaimedBundleThisPass();
		partyCoordinator.updateLocalSpiritOffer(
			getLocalPlayerName(),
			spiritTracker.getSpiritPass(),
			spiritTracker.getCurrentOffers(),
			claimed,
			claimed != null,
			localSupplyTracker.detectAccountSharingType(),
			localSupplyTracker.detectGimGroupName(),
			cachedWorldId,
			broadcast
		);
	}

	private void refreshClientThreadCache()
	{
		if (spiritTracker != null)
		{
			cachedInRaid = spiritTracker.isInToaRaid();
			cachedInNexus = spiritTracker.isInNexus();
		}
		cachedWorldId = client.getWorld();
		cachedLocalPlayerName = readLocalPlayerNameOnClientThread();
		if (partyCoordinator != null && localSupplyTracker != null)
		{
			partyCoordinator.setLocalGimRoster(
				localSupplyTracker.detectGimGroupName(),
				localSupplyTracker.detectGimGroupMemberNames()
			);
		}
		cachedRaidPlayerNames = cachedInRaid
			? readActiveRaidPlayerNamesOnClientThread()
			: Collections.emptySet();
	}

	private Set<String> readActiveRaidPlayerNamesOnClientThread()
	{
		Set<String> names = new HashSet<>();
		for (int varcId : TOA_PARTY_NAME_VARCS)
		{
			String raw = client.getVarcStrValue(varcId);
			String norm = PartySupplyCoordinator.normalizePlayerName(raw);
			if (!norm.isEmpty())
			{
				names.add(norm);
			}
		}
		WorldView wv = client.getTopLevelWorldView();
		if (wv != null)
		{
			for (Player p : wv.players())
			{
				if (p != null && p.getName() != null)
				{
					String norm = PartySupplyCoordinator.normalizePlayerName(p.getName());
					if (!norm.isEmpty())
					{
						names.add(norm);
					}
				}
			}
		}
		return names.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(names);
	}

	private void resetLatestResult()
	{
		synchronized (resultLock)
		{
			solveGeneration.incrementAndGet();
			latestResult = null;
		}
	}

	private String readLocalPlayerNameOnClientThread()
	{
		Player lp = client.getLocalPlayer();
		if (lp != null && lp.getName() != null && !lp.getName().isEmpty())
		{
			return lp.getName();
		}
		if (partyService.isInParty() && partyService.getLocalMember() != null)
		{
			String name = partyService.getLocalMember().getDisplayName();
			if (name != null && !name.isEmpty())
			{
				return name;
			}
		}
		return "You";
	}

	private String getLocalPlayerName()
	{
		return cachedLocalPlayerName;
	}

	private void recomputeAndRefreshUi()
	{
		if (!running || executor == null)
		{
			return;
		}
		final boolean inRaid = cachedInRaid;
		final int worldId = cachedWorldId;
		final int pass = spiritTracker.getSpiritPass();
		final RaidInvocations invocs = invocationTracker.getInvocations();
		final OptimizerPreferences prefs = activePreferences;
		final Set<String> raidNames = cachedRaidPlayerNames;
		final List<PlayerSupplyState> uiMembers = partyCoordinator.getOrderedMembers(inRaid, worldId, pass, raidNames);
		final boolean inParty = partyCoordinator.isInParty();

		final long localMemberId = getLocalMemberId();
		final String localName = cachedLocalPlayerName;
		final LocalSupplyTracker.SupplySnapshot supplySnap = localSupplyTracker.getSnapshot();
		final boolean inNexus = cachedInNexus;

		// Credit in-flight Nexus floor supplies to their assigned recipient before solving
		// so a second donor is not asked to drop a duplicate while the first donor's drop sits on the floor.
		final Map<Long, SupplyVector> floorCredit = inNexus
			? groundDropTracker.getInFlightSuppliesByRecipientId()
			: Collections.emptyMap();
		final List<PlayerSupplyState> solverMembers;
		if (floorCredit.isEmpty())
		{
			solverMembers = uiMembers;
		}
		else
		{
			solverMembers = new ArrayList<>(uiMembers.size());
			for (PlayerSupplyState m : uiMembers)
			{
				SupplyVector inFlight = floorCredit.get(m.getMemberId());
				solverMembers.add(inFlight == null
					? m
					: m.toBuilder().currentSupplies(m.getCurrentSupplies().add(inFlight)).build());
			}
		}

		final long gen = solveGeneration.incrementAndGet();
		pendingSolveTask.set(() ->
		{
			if (!running || solveGeneration.get() != gen)
			{
				return;
			}
			OptimizationResult solved = solver.solve(
				solverMembers,
				pass,
				invocs,
				prefs,
				() -> !running || solveGeneration.get() != gen
			);
			synchronized (resultLock)
			{
				// Discard stale async completions so resets or newer solves are never overwritten
				if (!running || solveGeneration.get() != gen)
				{
					return;
				}
				latestResult = solved;
			}
			List<com.toapartysuppliesoptimizer.solver.DropPlanGenerator.DropTransfer> drops =
				(solved == null || solved.isEmpty()) ? Collections.emptyList() : solved.getBestPlan().getDropPlan();
			// Background thread publishes the new drop plan WITHOUT reconciling local inventory/pouch deltas
			pendingDropTracker.recompute(
				localMemberId,
				localName,
				drops,
				supplySnap.getInventory(),
				supplySnap.getPouch(),
				inNexus,
				groundDropTracker.getActiveSupplyTypes(),
				false
			);
			groundDropTracker.recompute(localMemberId, localName, drops, inNexus);
			SwingUtilities.invokeLater(() ->
			{
				if (running && solveGeneration.get() == gen)
				{
					panel.updateState(inParty, pass, invocs, uiMembers, solved);
				}
			});
		});
		scheduleNextSolve();
	}

	private void scheduleNextSolve()
	{
		if (!running || executor == null || !solveWorkerActive.compareAndSet(false, true))
		{
			return;
		}
		executor.execute(() ->
		{
			try
			{
				Runnable task;
				while (running && (task = pendingSolveTask.getAndSet(null)) != null)
				{
					task.run();
				}
			}
			finally
			{
				solveWorkerActive.set(false);
				if (running && pendingSolveTask.get() != null)
				{
					scheduleNextSolve();
				}
			}
		});
	}

	private void refreshGroundDrops(OptimizationResult solved)
	{
		if (groundDropTracker == null || spiritTracker == null)
		{
			return;
		}
		groundDropTracker.recompute(
			getLocalMemberId(),
			cachedLocalPlayerName,
			(solved == null || solved.isEmpty()) ? Collections.emptyList() : solved.getBestPlan().getDropPlan(),
			cachedInNexus
		);
	}

	private void refreshPendingDrops(OptimizationResult solved)
	{
		if (pendingDropTracker == null || localSupplyTracker == null || spiritTracker == null)
		{
			return;
		}
		LocalSupplyTracker.SupplySnapshot snap = localSupplyTracker.getSnapshot();
		pendingDropTracker.recompute(
			getLocalMemberId(),
			cachedLocalPlayerName,
			(solved == null || solved.isEmpty()) ? Collections.emptyList() : solved.getBestPlan().getDropPlan(),
			snap.getInventory(),
			snap.getPouch(),
			cachedInNexus,
			groundDropTracker == null ? Collections.emptySet() : groundDropTracker.getActiveSupplyTypes(),
			false
		);
	}
}
