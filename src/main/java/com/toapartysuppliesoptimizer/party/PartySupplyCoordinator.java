package com.toapartysuppliesoptimizer.party;

import com.toapartysuppliesoptimizer.model.AccountSharingType;
import com.toapartysuppliesoptimizer.model.BundleType;
import com.toapartysuppliesoptimizer.model.PlayerSupplyState;
import com.toapartysuppliesoptimizer.model.RaidInvocations;
import com.toapartysuppliesoptimizer.model.SupplyVector;
import com.toapartysuppliesoptimizer.tracker.SupplyItemMapper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Item;
import net.runelite.client.party.PartyMember;
import net.runelite.client.party.PartyService;
import net.runelite.client.party.messages.UserSync;
import net.runelite.client.util.Text;

/**
 * Coordinates live party supply states over RuneLite's core {@link PartyService}
 * (sharing the exact same party session as Hub Party Panel), with seamless solo fallback.
 */
@Slf4j
public class PartySupplyCoordinator
{
	public static final long SOLO_LOCAL_MEMBER_ID = -1L;

	private final PartyService partyService;
	private final Map<Long, PlayerSupplyState> members = new ConcurrentHashMap<>();
	private final Map<Long, PlayerSupplyState> manualMembers = new ConcurrentHashMap<>();
	private final Map<Long, AccountSharingType> manualAccountTypeOverrides = new ConcurrentHashMap<>();
	private long nextManualId = -1000L;

	public PartySupplyCoordinator(PartyService partyService)
	{
		this.partyService = partyService;
	}

	public long getLocalMemberId()
	{
		if (partyService != null && partyService.isInParty() && partyService.getLocalMember() != null)
		{
			return partyService.getLocalMember().getMemberId();
		}
		return SOLO_LOCAL_MEMBER_ID;
	}

	public boolean isInParty()
	{
		return partyService != null && partyService.isInParty();
	}

	public void updateLocalInventory(
		String displayName,
		AccountSharingType detectedAccountType,
		String detectedGimGroupName,
		boolean hasSunKeris,
		SupplyVector combinedSupplies,
		boolean broadcast
	)
	{
		updateLocalInventory(
			displayName,
			detectedAccountType,
			detectedGimGroupName,
			hasSunKeris,
			combinedSupplies,
			SupplyVector.EMPTY,
			false,
			false,
			0,
			broadcast
		);
	}

	public void updateLocalInventory(
		String displayName,
		AccountSharingType detectedAccountType,
		String detectedGimGroupName,
		boolean hasSunKeris,
		SupplyVector inventorySupplies,
		SupplyVector pouchSupplies,
		boolean hasSupplyBag,
		boolean inRaid,
		int worldId,
		boolean broadcastPouch
	)
	{
		long localId = getLocalMemberId();
		AccountSharingType baseType = detectedAccountType == null ? AccountSharingType.MAIN : detectedAccountType;
		AccountSharingType effectiveType = manualAccountTypeOverrides.getOrDefault(localId, baseType);
		String normalizedDetectedGim = detectedGimGroupName == null ? "" : detectedGimGroupName.trim();
		SupplyVector safeInv = inventorySupplies == null ? SupplyVector.EMPTY : inventorySupplies;
		SupplyVector safePouch = pouchSupplies == null ? SupplyVector.EMPTY : pouchSupplies;
		SupplyVector combined = safeInv.add(safePouch);

		members.compute(localId, (id, existing) ->
		{
			PlayerSupplyState.PlayerSupplyStateBuilder b = existing == null
				? PlayerSupplyState.builder().memberId(id)
				: existing.toBuilder();
			String effectiveGimGroup = !normalizedDetectedGim.isEmpty()
				? normalizedDetectedGim
				: (existing != null && existing.getGimGroupName() != null ? existing.getGimGroupName() : "");
			return b
				.displayName(displayName != null && !displayName.isEmpty() ? displayName : "You")
				.accountSharingType(effectiveType)
				.gimGroupName(effectiveGimGroup)
				.hasSunKeris(hasSunKeris)
				.hasSupplyBag(hasSupplyBag)
				.inventorySupplies(safeInv)
				.pouchSupplies(safePouch)
				.currentSupplies(combined)
				.inventorySynced(true)
				.pluginSynced(true)
				.inRaid(inRaid)
				.worldId(worldId)
				.lastUpdatedMs(System.currentTimeMillis())
				.build();
		});

		// Clean up solo placeholder once inside a real RuneLite party
		if (localId != SOLO_LOCAL_MEMBER_ID)
		{
			members.remove(SOLO_LOCAL_MEMBER_ID);
		}

		if (broadcastPouch && isInParty())
		{
			PlayerSupplyState saved = members.get(localId);
			String broadcastGim = saved != null && saved.isGim() ? saved.getGimGroupName() : "";
			partyService.send(new ToaSupplyPouchMessage(
				safePouch.toArray(),
				effectiveType.ordinal(),
				broadcastGim,
				inRaid,
				worldId
			));
		}
	}

	public void updateLocalSpiritOffer(
		String displayName,
		int spiritPass,
		Map<BundleType, SupplyVector> offers,
		BundleType claimedBundle,
		boolean claimedAlreadyInSupplies,
		AccountSharingType accountType,
		String gimGroupName,
		int worldId,
		boolean broadcast
	)
	{
		long localId = getLocalMemberId();
		AccountSharingType effectiveType = manualAccountTypeOverrides.getOrDefault(
			localId, accountType == null ? AccountSharingType.MAIN : accountType);
		String effectiveGim = (effectiveType == AccountSharingType.GIM && gimGroupName != null) ? gimGroupName.trim() : "";
		SupplyVector life = offers.getOrDefault(BundleType.LIFE, SupplyVector.EMPTY);
		SupplyVector chaos = offers.getOrDefault(BundleType.CHAOS, SupplyVector.EMPTY);
		SupplyVector power = offers.getOrDefault(BundleType.POWER, SupplyVector.EMPTY);

		members.compute(localId, (id, existing) ->
		{
			PlayerSupplyState.PlayerSupplyStateBuilder b = existing == null
				? PlayerSupplyState.builder().memberId(id).displayName(displayName)
				: existing.toBuilder();
			return b
				.displayName(displayName != null && !displayName.isEmpty() ? displayName : "You")
				.accountSharingType(effectiveType)
				.gimGroupName(!effectiveGim.isEmpty() ? effectiveGim : (existing != null ? existing.getGimGroupName() : ""))
				.pluginSynced(true)
				.inRaid(true)
				.worldId(worldId)
				.spiritPass(spiritPass)
				.offeredBundles(PlayerSupplyState.bundleMap(life, chaos, power))
				.claimedBundle(claimedBundle)
				.claimedAlreadyInSupplies(claimedBundle != null && claimedAlreadyInSupplies)
				.lastUpdatedMs(System.currentTimeMillis())
				.build();
		});

		if (broadcast && isInParty())
		{
			PlayerSupplyState saved = members.get(localId);
			String wireGim = saved != null && saved.isGim() ? saved.getGimGroupName() : "";
			partyService.send(new ToaSpiritOfferMessage(
				spiritPass,
				life.toArray(),
				chaos.toArray(),
				power.toArray(),
				claimedBundle == null ? -1 : claimedBundle.ordinal(),
				claimedBundle != null && claimedAlreadyInSupplies,
				effectiveType.ordinal(),
				wireGim,
				worldId
			));
		}
	}

	public void broadcastSyncRequest()
	{
		if (isInParty())
		{
			partyService.send(new ToaSyncRequestMessage());
			partyService.send(new UserSync());
		}
	}

	/**
	 * Hydrates all current RuneLite party members from their cached {@link PartyMember} data
	 * (populated by RuneLite's {@code PartyDataService} / Hub Party Panel).
	 *
	 * @return true if any member state changed
	 */
	public boolean syncAllFromPartyMembers()
	{
		if (!isInParty() || partyService.getMembers() == null)
		{
			return false;
		}
		boolean changed = false;
		for (PartyMember m : partyService.getMembers())
		{
			changed |= handlePartyMemberData(m);
		}
		return changed;
	}

	/**
	 * Ingests live character name, main inventory supplies, Sun Keris, and Supply Bag presence
	 * from RuneLite's core {@link PartyMember} (populated by {@code PartyDataService} / Hub Party Panel).
	 * This is the single source of truth for remote inventory, worn gear, and display names;
	 * any ToA Supply Pouch contents from {@link ToaSupplyPouchMessage} are preserved and added on top.
	 *
	 * @return true if tracked member state meaningfully changed
	 */
	public boolean handlePartyMemberData(PartyMember member)
	{
		if (member == null || member.getMemberId() == getLocalMemberId())
		{
			return false;
		}
		return handlePartyDataUpdate(
			member.getMemberId(),
			member.getDisplayName(),
			member.getInv(),
			member.getWorn()
		);
	}

	/**
	 * Package-visible overload for direct unit testing without constructing {@link PartyMember}.
	 */
	public boolean handlePartyDataUpdate(long memberId, String rawName, Item[] inv, Item[] worn)
	{
		if (memberId == getLocalMemberId())
		{
			return false;
		}
		String trimmedName = rawName == null ? "" : rawName.trim();
		boolean hasName = !trimmedName.isEmpty() && !"You".equals(trimmedName);
		boolean hasInv = inv != null;
		boolean hasWorn = worn != null;
		if (!hasName && !hasInv && !hasWorn)
		{
			return false;
		}

		SupplyVector invSupplies = hasInv ? SupplyItemMapper.fromItems(inv, false) : null;
		boolean kerisDetected = SupplyItemMapper.containsSunKeris(inv) || SupplyItemMapper.containsSunKeris(worn);
		boolean bagDetected = hasInv && SupplyItemMapper.containsSupplyBag(inv);
		AtomicBoolean changed = new AtomicBoolean(false);

		members.compute(memberId, (id, existing) ->
		{
			String nextName = hasName
				? trimmedName
				: (existing != null && existing.getDisplayName() != null && !existing.getDisplayName().isEmpty()
					? existing.getDisplayName()
					: resolveMemberName(id, null));
			AccountSharingType effectiveType = manualAccountTypeOverrides.getOrDefault(
				id, existing != null ? existing.getEffectiveAccountType() : AccountSharingType.MAIN);
			SupplyVector nextInv = hasInv
				? invSupplies
				: (existing != null ? existing.getInventorySupplies() : SupplyVector.EMPTY);
			SupplyVector existingPouch = existing != null ? existing.getPouchSupplies() : SupplyVector.EMPTY;
			SupplyVector nextCombined = nextInv.add(existingPouch);
			boolean nextInvSynced = hasInv || (existing != null && existing.isInventorySynced());
			boolean nextKeris = (hasInv || hasWorn)
				? kerisDetected
				: (existing != null && existing.isHasSunKeris());
			boolean nextHasBag = hasInv
				? bagDetected
				: (existing != null && existing.isHasSupplyBag());

			if (existing != null
				&& existing.isHubPartySynced()
				&& Objects.equals(nextName, existing.getDisplayName())
				&& effectiveType == existing.getEffectiveAccountType()
				&& Objects.equals(nextInv, existing.getInventorySupplies())
				&& Objects.equals(nextCombined, existing.getCurrentSupplies())
				&& nextInvSynced == existing.isInventorySynced()
				&& nextKeris == existing.isHasSunKeris()
				&& nextHasBag == existing.isHasSupplyBag())
			{
				return existing;
			}

			changed.set(true);
			PlayerSupplyState.PlayerSupplyStateBuilder b = existing == null
				? PlayerSupplyState.builder().memberId(id).gimGroupName("").inRaid(false).worldId(0)
				: existing.toBuilder();
			return b
				.displayName(nextName)
				.accountSharingType(effectiveType)
				.hasSunKeris(nextKeris)
				.inventorySupplies(nextInv)
				.pouchSupplies(existingPouch)
				.currentSupplies(nextCombined)
				.inventorySynced(nextInvSynced)
				.hubPartySynced(true)
				.hasSupplyBag(nextHasBag)
				.lastUpdatedMs(System.currentTimeMillis())
				.build();
		});

		return changed.get();
	}

	public void broadcastInvocations(RaidInvocations invocations)
	{
		if (invocations == null || !isInParty())
		{
			return;
		}
		partyService.send(new ToaInvocationsSyncMessage(
			invocations.toBitmask(),
			invocations.getRaidLevel(),
			invocations.isDetectedFromBoard()
		));
	}

	public void handlePouchMessage(ToaSupplyPouchMessage msg)
	{
		if (msg == null)
		{
			return;
		}
		long memberId = msg.getMemberId();
		AccountSharingType effectiveType = manualAccountTypeOverrides.getOrDefault(memberId, msg.toAccountSharingType());
		String msgGim = msg.getGimGroupName() == null ? "" : msg.getGimGroupName().trim();
		SupplyVector nextPouch = msg.toPouchVector();

		members.compute(memberId, (id, existing) ->
		{
			String name = (existing != null && existing.getDisplayName() != null
				&& !existing.getDisplayName().isEmpty() && !existing.getDisplayName().startsWith("Player "))
				? existing.getDisplayName()
				: resolveMemberName(memberId, null);
			PlayerSupplyState.PlayerSupplyStateBuilder b = existing == null
				? PlayerSupplyState.builder().memberId(id)
				: existing.toBuilder();
			String gimGroup = !msgGim.isEmpty()
				? msgGim
				: (existing != null && existing.getGimGroupName() != null ? existing.getGimGroupName() : "");
			SupplyVector existingInv = existing != null ? existing.getInventorySupplies() : SupplyVector.EMPTY;
			return b
				.displayName(name)
				.accountSharingType(effectiveType)
				.gimGroupName(gimGroup)
				.inventorySupplies(existingInv)
				.pouchSupplies(nextPouch)
				.currentSupplies(existingInv.add(nextPouch))
				.inventorySynced(true)
				.pluginSynced(true)
				.inRaid(msg.isInRaid())
				.worldId(msg.getWorldId())
				.lastUpdatedMs(System.currentTimeMillis())
				.build();
		});
	}

	public void handleSpiritOfferMessage(ToaSpiritOfferMessage msg)
	{
		if (msg == null)
		{
			return;
		}
		long memberId = msg.getMemberId();
		AccountSharingType effectiveType = manualAccountTypeOverrides.getOrDefault(memberId, msg.toAccountSharingType());
		String msgGim = msg.getGimGroupName() == null ? "" : msg.getGimGroupName().trim();

		members.compute(memberId, (id, existing) ->
		{
			String name = (existing != null && existing.getDisplayName() != null
				&& !existing.getDisplayName().isEmpty() && !existing.getDisplayName().startsWith("Player "))
				? existing.getDisplayName()
				: resolveMemberName(memberId, null);
			boolean alreadySynced = existing != null && existing.isInventorySynced();
			PlayerSupplyState.PlayerSupplyStateBuilder b = existing == null
				? PlayerSupplyState.builder().memberId(id).inventorySynced(false)
				: existing.toBuilder();
			String gimGroup = !msgGim.isEmpty()
				? msgGim
				: (existing != null && existing.getGimGroupName() != null ? existing.getGimGroupName() : "");
			return b
				.displayName(name)
				.accountSharingType(effectiveType)
				.gimGroupName(gimGroup)
				.inventorySynced(alreadySynced)
				.pluginSynced(true)
				.inRaid(true)
				.worldId(msg.getWorldId() > 0 ? msg.getWorldId() : (existing != null ? existing.getWorldId() : 0))
				.spiritPass(msg.getSpiritPass())
				.offeredBundles(msg.toBundleMap())
				.claimedBundle(msg.getClaimedBundle())
				.claimedAlreadyInSupplies(msg.getClaimedBundle() != null && msg.isClaimedAlreadyInSupplies())
				.lastUpdatedMs(System.currentTimeMillis())
				.build();
		});
	}

	public void handleMemberJoined(long memberId)
	{
		String name = resolveMemberName(memberId, null);
		members.putIfAbsent(memberId, PlayerSupplyState.builder()
			.memberId(memberId)
			.displayName(name)
			.accountSharingType(AccountSharingType.MAIN)
			.gimGroupName("")
			.inventorySynced(false)
			.inRaid(false)
			.worldId(0)
			.lastUpdatedMs(System.currentTimeMillis())
			.build());
		if (partyService != null)
		{
			handlePartyMemberData(partyService.getMemberById(memberId));
		}
	}

	public void handleMemberLeft(long memberId)
	{
		members.remove(memberId);
		manualAccountTypeOverrides.remove(memberId);
	}

	public void handlePartyChanged()
	{
		members.clear();
		manualAccountTypeOverrides.clear();
		if (isInParty() && partyService.getMembers() != null)
		{
			for (PartyMember m : partyService.getMembers())
			{
				handleMemberJoined(m.getMemberId());
			}
		}
	}

	/**
	 * Clears stale spirit offers/claims strictly older than {@code newPass} without wiping
	 * teammates who have already scanned {@code newPass} (e.g. entered Nexus 1-2 ticks earlier).
	 */
	public void clearSpiritOffersBeforePass(int newPass)
	{
		for (Long key : members.keySet())
		{
			members.computeIfPresent(key, (id, existing) -> existing.getSpiritPass() < newPass
				? existing.toBuilder()
					.spiritPass(0)
					.offeredBundles(Collections.emptyMap())
					.claimedBundle(null)
					.claimedAlreadyInSupplies(false)
					.build()
				: existing);
		}
		for (Long key : manualMembers.keySet())
		{
			manualMembers.computeIfPresent(key, (id, existing) -> existing.getSpiritPass() < newPass
				? existing.toBuilder()
					.spiritPass(0)
					.offeredBundles(Collections.emptyMap())
					.claimedBundle(null)
					.claimedAlreadyInSupplies(false)
					.build()
				: existing);
		}
	}

	/**
	 * Clears all spirit offers/claims across both live and manual members (used on full raid exit).
	 */
	public void clearAllSpiritOffers()
	{
		clearSpiritOffersBeforePass(Integer.MAX_VALUE);
	}

	public boolean isManualMember(long memberId)
	{
		return manualMembers.containsKey(memberId);
	}

	public long allocateManualMemberId()
	{
		return nextManualId--;
	}

	public void upsertManualMember(PlayerSupplyState member)
	{
		if (member == null)
		{
			return;
		}
		boolean isExisting = member.getMemberId() <= -1000L && manualMembers.containsKey(member.getMemberId());
		// Respect OSRS ToA's 8-player raid cap when adding brand-new manual teammates
		if (!isExisting && (members.size() + manualMembers.size()) >= 8)
		{
			return;
		}
		long id = member.getMemberId() <= -1000L ? member.getMemberId() : allocateManualMemberId();
		manualMembers.put(id, member.toBuilder()
			.memberId(id)
			.lastUpdatedMs(System.currentTimeMillis())
			.build());
	}

	public void removeManualMember(long memberId)
	{
		manualMembers.remove(memberId);
		manualAccountTypeOverrides.remove(memberId);
	}

	public void syncManualMembersSpiritPass(int spiritPass)
	{
		for (Long key : manualMembers.keySet())
		{
			manualMembers.computeIfPresent(key, (id, p) -> !p.getOfferedBundles().isEmpty()
				? p.toBuilder().spiritPass(spiritPass).build()
				: p);
		}
	}

	public void cycleMemberAccountType(long memberId)
	{
		if (manualMembers.containsKey(memberId))
		{
			manualMembers.computeIfPresent(memberId, (id, cur) -> cur.toBuilder()
				.accountSharingType(cur.getEffectiveAccountType().next())
				.build());
			return;
		}
		members.computeIfPresent(memberId, (id, current) ->
		{
			AccountSharingType next = current.getEffectiveAccountType().next();
			manualAccountTypeOverrides.put(id, next);
			// Preserve gimGroupName so cycling GIM -> IM -> Main -> GIM does not lose real GIM group identity
			return current.toBuilder()
				.accountSharingType(next)
				.build();
		});
	}

	public List<PlayerSupplyState> getOrderedMembers()
	{
		return getOrderedMembers(false, 0, 1, Collections.emptySet());
	}

	public List<PlayerSupplyState> getOrderedMembers(boolean localInRaid, int localWorldId, int spiritPass)
	{
		return getOrderedMembers(localInRaid, localWorldId, spiritPass, Collections.emptySet());
	}

	/**
	 * Returns party members ordered local-first for UI display.
	 * When {@code localInRaid} is true, filters out non-raid RuneLite party members (e.g. bankstanders
	 * or a second ToA raid team on another world) using both native plugin raid presence and
	 * {@code activeRaidPlayerNames} (read from ToA HUD VarcStrs + current raid scene) so teammates
	 * running Hub Party Panel without this plugin stay included while non-raiders are excluded.
	 */
	public List<PlayerSupplyState> getOrderedMembers(
		boolean localInRaid,
		int localWorldId,
		int spiritPass,
		Set<String> activeRaidPlayerNames
	)
	{
		// Ensure all active RuneLite party members appear in the table and stay hydrated from PartyMember
		if (isInParty() && partyService.getMembers() != null)
		{
			for (PartyMember m : partyService.getMembers())
			{
				handleMemberJoined(m.getMemberId());
			}
		}

		long localId = getLocalMemberId();
		boolean hasRaidRoster = activeRaidPlayerNames != null && !activeRaidPlayerNames.isEmpty();
		List<PlayerSupplyState> list = new ArrayList<>();
		for (PlayerSupplyState p : members.values())
		{
			if (localInRaid && p.getMemberId() != localId)
			{
				String normName = normalizePlayerName(p.getDisplayName());
				boolean inRaidRoster = hasRaidRoster && !normName.isEmpty() && activeRaidPlayerNames.contains(normName);

				if (p.isPluginSynced())
				{
					boolean sameWorld = localWorldId <= 0 || p.getWorldId() <= 0 || p.getWorldId() == localWorldId;
					boolean activeInThisRaid = inRaidRoster
						|| (p.isInRaid() && sameWorld)
						|| (p.hasScannedSpirit(spiritPass) && sameWorld);
					if (!activeInThisRaid)
					{
						continue;
					}
				}
				else
				{
					boolean activeInThisRaid = hasRaidRoster
						? (inRaidRoster || p.hasScannedSpirit(spiritPass))
						: (p.hasScannedSpirit(spiritPass) || p.isHasSupplyBag() || p.isInRaid());
					if (!activeInThisRaid)
					{
						continue;
					}
				}
			}
			list.add(p);
		}
		list.addAll(manualMembers.values());
		list.sort(Comparator
			.comparing((PlayerSupplyState p) -> p.getMemberId() != localId)
			.thenComparing(p -> isManualMember(p.getMemberId()))
			.thenComparing(p -> p.getDisplayName() == null ? "" : p.getDisplayName(), String.CASE_INSENSITIVE_ORDER));
		return list;
	}

	public static String normalizePlayerName(String name)
	{
		if (name == null || name.isEmpty())
		{
			return "";
		}
		return Text.standardize(Text.toJagexName(name));
	}

	private String resolveMemberName(long memberId, String fallbackName)
	{
		if (fallbackName != null && !fallbackName.isEmpty() && !"You".equals(fallbackName))
		{
			return fallbackName;
		}
		if (partyService != null)
		{
			PartyMember m = partyService.getMemberById(memberId);
			if (m != null && m.getDisplayName() != null && !m.getDisplayName().isEmpty())
			{
				return m.getDisplayName();
			}
		}
		return "Player " + Math.abs(memberId % 1000);
	}
}
