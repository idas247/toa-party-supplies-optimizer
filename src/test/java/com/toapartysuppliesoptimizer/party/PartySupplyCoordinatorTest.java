package com.toapartysuppliesoptimizer.party;

import com.toapartysuppliesoptimizer.model.AccountSharingType;
import com.toapartysuppliesoptimizer.model.BundleType;
import com.toapartysuppliesoptimizer.model.OptimizerPreferences;
import com.toapartysuppliesoptimizer.model.PlayerSupplyState;
import com.toapartysuppliesoptimizer.model.RaidInvocations;
import com.toapartysuppliesoptimizer.model.SupplyType;
import com.toapartysuppliesoptimizer.model.SupplyVector;
import com.toapartysuppliesoptimizer.solver.GroupSupplySolver;
import com.toapartysuppliesoptimizer.solver.OptimizationResult;
import com.toapartysuppliesoptimizer.ui.InlineMemberEditorPanel;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.Item;
import net.runelite.api.gameval.ItemID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartySupplyCoordinatorTest
{
	@Test
	void ingestsHubPartyInventoryWornKerisAndSupplyBag()
	{
		PartySupplyCoordinator coordinator = new PartySupplyCoordinator(null);

		// Simulate PartyMember.getInv() with null empty slots and Hub Party items
		Item[] inv = new Item[]{
			new Item(ItemID._4DOSEPOTIONOFSARADOMIN, 1),
			null,
			new Item(ItemID._3DOSEPOTIONOFSARADOMIN, 1),
			new Item(ItemID._4DOSE2RESTORE, 1),
			new Item(ItemID.SANFEW_SALVE_4_DOSE, 1),
			new Item(ItemID.TOA_SUPPLY_STATS_2, 1),
			new Item(ItemID.TOA_MIDRAIDLOOT_BAG, 1)
		};
		Item[] worn = new Item[]{
			null,
			new Item(ItemID.KERIS_PARTISAN_SUN, 1)
		};

		boolean changed = coordinator.handlePartyDataUpdate(101L, "RaidBuddy", inv, worn);
		assertTrue(changed);

		// Identical repeat update should report no change
		assertFalse(coordinator.handlePartyDataUpdate(101L, "RaidBuddy", inv, worn));

		List<PlayerSupplyState> members = coordinator.getOrderedMembers();
		assertEquals(1, members.size());
		PlayerSupplyState buddy = members.get(0);
		assertEquals("RaidBuddy", buddy.getDisplayName());
		assertTrue(buddy.isHubPartySynced());
		assertFalse(buddy.isPluginSynced());
		assertTrue(buddy.isInventorySynced());
		assertTrue(buddy.isHasSunKeris());
		assertTrue(buddy.isHasSupplyBag());
		assertEquals(7, buddy.getCurrentSupplies().get(SupplyType.BREW));
		assertEquals(8, buddy.getCurrentSupplies().get(SupplyType.RESTORE));
		assertEquals(2, buddy.getCurrentSupplies().get(SupplyType.SALT));
	}

	@Test
	void combinesPartyDataInventoryWithToaSupplyPouchMessage()
	{
		PartySupplyCoordinator coordinator = new PartySupplyCoordinator(null);

		// Main inventory + Sun Keris come from RuneLite's PartyDataService (Hub Party Panel)
		Item[] hubInv = new Item[]{
			new Item(ItemID._4DOSEPOTIONOFSARADOMIN, 1),
			new Item(ItemID.TOA_MIDRAIDLOOT_BAG, 1)
		};
		Item[] hubWorn = new Item[]{new Item(ItemID.KERIS_PARTISAN_SUN, 1)};
		assertTrue(coordinator.handlePartyDataUpdate(202L, "PluginPal", hubInv, hubWorn));

		// Lightweight ToaSupplyPouchMessage layers ONLY closed pouch supplies + account type on top
		SupplyVector pouchSupplies = SupplyVector.builder()
			.add(SupplyType.SALT, 4)
			.add(SupplyType.AMBROSIA, 2)
			.build();
		ToaSupplyPouchMessage msg = new ToaSupplyPouchMessage(
			pouchSupplies.toArray(),
			AccountSharingType.GIM.ordinal(),
			"BlueHelms",
			true,
			330
		);
		msg.setMemberId(202L);
		coordinator.handlePouchMessage(msg);

		PlayerSupplyState pal = coordinator.getOrderedMembers().get(0);
		assertTrue(pal.isPluginSynced());
		assertTrue(pal.isHubPartySynced());
		assertTrue(pal.isHasSunKeris());
		assertTrue(pal.isHasSupplyBag());
		assertEquals(AccountSharingType.GIM, pal.getEffectiveAccountType());
		assertEquals(4, pal.getCurrentSupplies().get(SupplyType.BREW));
		assertEquals(4, pal.getCurrentSupplies().get(SupplyType.SALT));
		assertEquals(2, pal.getCurrentSupplies().get(SupplyType.AMBROSIA));

		// Subsequent PartyDataService tick updates live inventory (sipped 2 brew doses) while keeping pouch intact
		Item[] laterHubInv = new Item[]{
			new Item(ItemID._2DOSEPOTIONOFSARADOMIN, 1),
			new Item(ItemID.TOA_MIDRAIDLOOT_BAG, 1)
		};
		assertTrue(coordinator.handlePartyDataUpdate(202L, "PluginPal", laterHubInv, hubWorn));

		pal = coordinator.getOrderedMembers().get(0);
		assertEquals(2, pal.getCurrentSupplies().get(SupplyType.BREW));
		assertEquals(4, pal.getCurrentSupplies().get(SupplyType.SALT));
		assertEquals(2, pal.getCurrentSupplies().get(SupplyType.AMBROSIA));
	}

	@Test
	void preservesManualAccountTypeOverrideAcrossHubPartyUpdates()
	{
		PartySupplyCoordinator coordinator = new PartySupplyCoordinator(null);
		Item[] inv1 = new Item[]{new Item(ItemID._4DOSEPOTIONOFSARADOMIN, 1)};
		coordinator.handlePartyDataUpdate(303L, "IronFriend", inv1, null);

		// Cycle Main -> GIM -> IM
		coordinator.cycleMemberAccountType(303L);
		coordinator.cycleMemberAccountType(303L);

		// New Hub Party inventory update arrives after sipping a brew
		Item[] inv2 = new Item[]{new Item(ItemID._3DOSEPOTIONOFSARADOMIN, 1)};
		assertTrue(coordinator.handlePartyDataUpdate(303L, "IronFriend", inv2, null));

		PlayerSupplyState friend = coordinator.getOrderedMembers().get(0);
		assertEquals(AccountSharingType.IRON, friend.getEffectiveAccountType());
		assertEquals(3, friend.getCurrentSupplies().get(SupplyType.BREW));
	}

	@Test
	void raidRosterFiltersBankstandersWhileKeepingHubPartyRaiders()
	{
		PartySupplyCoordinator coordinator = new PartySupplyCoordinator(null);
		coordinator.updateLocalInventory("LocalMe", AccountSharingType.MAIN, "", true, SupplyVector.EMPTY, SupplyVector.EMPTY, false, true, 330, false);

		Item[] raiderInv = new Item[]{new Item(ItemID._4DOSEPOTIONOFSARADOMIN, 1)};
		coordinator.handlePartyDataUpdate(401L, "Cool_Raider", raiderInv, null);
		coordinator.handlePartyDataUpdate(402L, "Bank Stander", raiderInv, null);

		Set<String> activeRaidNames = new HashSet<>(Arrays.asList(
			PartySupplyCoordinator.normalizePlayerName("LocalMe"),
			PartySupplyCoordinator.normalizePlayerName("<img=2>Cool\u00a0Raider")
		));

		List<PlayerSupplyState> inRaidMembers = coordinator.getOrderedMembers(true, 330, 1, activeRaidNames);
		assertEquals(2, inRaidMembers.size());
		assertEquals("LocalMe", inRaidMembers.get(0).getDisplayName());
		assertEquals("Cool_Raider", inRaidMembers.get(1).getDisplayName());

		// Outside raid, all RuneLite party members remain visible
		List<PlayerSupplyState> lobbyMembers = coordinator.getOrderedMembers(false, 330, 1, Collections.emptySet());
		assertEquals(3, lobbyMembers.size());
	}

	@Test
	void manualPouchAndSpiritOverridePersistsAcrossLiveHubPartyUpdates()
	{
		PartySupplyCoordinator coordinator = new PartySupplyCoordinator(null);

		// Hub Party teammate starts with 1 full Brew in inventory
		Item[] inv1 = new Item[]{
			new Item(ItemID._4DOSEPOTIONOFSARADOMIN, 1),
			new Item(ItemID.TOA_MIDRAIDLOOT_BAG, 1)
		};
		coordinator.handlePartyDataUpdate(501L, "HubTeammate", inv1, null);

		// User manually enters Pouch (1 Salt, 0.5 Ambrosia) and Spirit #1 rolls via inline editor
		SupplyVector manualPouch = SupplyVector.builder()
			.add(SupplyType.SALT, 2)
			.add(SupplyType.AMBROSIA, 1)
			.build();
		Map<BundleType, SupplyVector> offers = PlayerSupplyState.bundleMap(
			SupplyVector.builder().add(SupplyType.AMBROSIA, 4).add(SupplyType.NECTAR, 12).build(),
			SupplyVector.builder().add(SupplyType.SALT, 2).add(SupplyType.AMBROSIA, 2).build(),
			SupplyVector.builder().add(SupplyType.SALT, 4).add(SupplyType.ADRENALINE, 2).build()
		);
		coordinator.applyManualOverride(501L, manualPouch, true, 1, offers, null, true);

		// 1-click quick lock to CHAOS
		coordinator.setQuickLockBundle(501L, 1, BundleType.CHAOS);

		// Live Hub Party tick arrives after teammate drinks 1 brew dose
		Item[] inv2 = new Item[]{
			new Item(ItemID._3DOSEPOTIONOFSARADOMIN, 1),
			new Item(ItemID.TOA_MIDRAIDLOOT_BAG, 1)
		};
		assertTrue(coordinator.handlePartyDataUpdate(501L, "HubTeammate", inv2, null));

		PlayerSupplyState teammate = coordinator.getOrderedMembers().get(0);
		assertEquals(3, teammate.getInventorySupplies().get(SupplyType.BREW));
		assertEquals(2, teammate.getPouchSupplies().get(SupplyType.SALT));
		assertEquals(1, teammate.getPouchSupplies().get(SupplyType.AMBROSIA));
		assertEquals(3, teammate.getCurrentSupplies().get(SupplyType.BREW));
		assertEquals(2, teammate.getCurrentSupplies().get(SupplyType.SALT));
		assertEquals(1, teammate.getCurrentSupplies().get(SupplyType.AMBROSIA));
		assertTrue(teammate.hasScannedSpirit(1));
		assertEquals(BundleType.CHAOS, teammate.getClaimedBundle());

		// Clearing Spirit rolls resets scan to Waiting while keeping Pouch intact
		coordinator.applyManualOverride(501L, manualPouch, true, 1, Collections.emptyMap(), null, false);
		teammate = coordinator.getOrderedMembers().get(0);
		assertFalse(teammate.hasScannedSpirit(1));
		assertEquals(2, teammate.getPouchSupplies().get(SupplyType.SALT));
		assertEquals(3, teammate.getCurrentSupplies().get(SupplyType.BREW));
	}

	@Test
	void parsesAndFormatsDecimalWholeItemInputsAccurately()
	{
		assertEquals(1, InlineMemberEditorPanel.parseItemsToDoses("0.5", SupplyType.AMBROSIA));
		assertEquals(2, InlineMemberEditorPanel.parseItemsToDoses("1", SupplyType.SALT));
		assertEquals(3, InlineMemberEditorPanel.parseItemsToDoses("1.5", SupplyType.SALT));
		assertEquals(1, InlineMemberEditorPanel.parseItemsToDoses("1/2", SupplyType.AMBROSIA));
		assertEquals(6, InlineMemberEditorPanel.parseItemsToDoses("1.5", SupplyType.NECTAR));
		assertEquals(1, InlineMemberEditorPanel.parseItemsToDoses("0.25", SupplyType.TEARS));
		assertEquals(0, InlineMemberEditorPanel.parseItemsToDoses("", SupplyType.SALT));
		assertEquals(0, InlineMemberEditorPanel.parseItemsToDoses("abc", SupplyType.SALT));

		assertEquals("0", InlineMemberEditorPanel.formatDosesAsItems(0, SupplyType.SALT));
		assertEquals("0.5", InlineMemberEditorPanel.formatDosesAsItems(1, SupplyType.AMBROSIA));
		assertEquals("2", InlineMemberEditorPanel.formatDosesAsItems(4, SupplyType.SALT));
		assertEquals("1.25", InlineMemberEditorPanel.formatDosesAsItems(5, SupplyType.NECTAR));
	}

	@Test
	void ignoresUnknownPlaceholderGhostMembers()
	{
		PartySupplyCoordinator coordinator = new PartySupplyCoordinator(null);
		assertFalse(coordinator.handlePartyDataUpdate(999L, "<unknown>", null, null));
		assertTrue(coordinator.getOrderedMembers().isEmpty());
	}

	@Test
	void autoTagsGimTeammateAndPicksHigherAmbrosiaLifeWhenSharingChaos()
	{
		PartySupplyCoordinator coordinator = new PartySupplyCoordinator(null);
		coordinator.setLocalGimRoster("Four Elders", new HashSet<>(Arrays.asList("elder yaya", "gim buddy")));
		coordinator.updateLocalInventory(
			"Elder Yaya",
			AccountSharingType.GIM,
			"Four Elders",
			true,
			SupplyVector.builder().add(SupplyType.BREW, 16).add(SupplyType.RESTORE, 16).build(),
			SupplyVector.EMPTY,
			false,
			true,
			477,
			false
		);

		// Hub Party teammate arrives with lower held brews/restores and no native plugin
		Item[] mateInv = new Item[]{
			new Item(ItemID._4DOSEPOTIONOFSARADOMIN, 1),
			new Item(ItemID._4DOSE2RESTORE, 1)
		};
		coordinator.handlePartyDataUpdate(777L, "Gim Buddy", mateInv, null);

		// Both rolled identical Chaos (5 Nectar, 2 Salt) and standard Power,
		// while Elder Yaya rolled 2-Ambrosia Life and Gim Buddy rolled 1-Ambrosia Life
		SupplyVector sameChaos = SupplyVector.builder()
			.add(SupplyType.NECTAR, 20)
			.add(SupplyType.SALT, 4)
			.build();
		SupplyVector stdPower = SupplyVector.builder()
			.add(SupplyType.SALT, 4)
			.add(SupplyType.ADRENALINE, 2)
			.build();
		SupplyVector life2Amb = SupplyVector.builder()
			.add(SupplyType.AMBROSIA, 4)
			.add(SupplyType.NECTAR, 20)
			.add(SupplyType.TEARS, 20)
			.add(SupplyType.SCARAB, 4)
			.build();
		SupplyVector life1Amb = SupplyVector.builder()
			.add(SupplyType.AMBROSIA, 2)
			.add(SupplyType.NECTAR, 20)
			.add(SupplyType.TEARS, 20)
			.add(SupplyType.SCARAB, 4)
			.build();

		coordinator.applyManualOverride(
			PartySupplyCoordinator.SOLO_LOCAL_MEMBER_ID,
			SupplyVector.EMPTY,
			false,
			1,
			PlayerSupplyState.bundleMap(life2Amb, sameChaos, stdPower),
			null,
			true
		);
		coordinator.applyManualOverride(
			777L,
			SupplyVector.EMPTY,
			true,
			1,
			PlayerSupplyState.bundleMap(life1Amb, sameChaos, stdPower),
			null,
			true
		);

		List<PlayerSupplyState> members = coordinator.getOrderedMembers();
		assertEquals(2, members.size());
		PlayerSupplyState local = members.get(0);
		PlayerSupplyState mate = members.get(1);

		// Hub Party teammate was auto-detected as GIM in "Four Elders" and can share both ways
		assertEquals(AccountSharingType.GIM, mate.getEffectiveAccountType());
		assertEquals("Four Elders", mate.getGimGroupName());
		assertTrue(local.canDropTo(mate));
		assertTrue(mate.canDropTo(local));

		// Solver MUST give Elder Yaya the 2-Ambrosia Life and Gim Buddy the identical Chaos (not vice versa!)
		GroupSupplySolver solver = new GroupSupplySolver();
		OptimizationResult result = solver.solve(
			members,
			1,
			RaidInvocations.DEFAULT,
			OptimizerPreferences.forPreset(OptimizerPreferences.Preset.BALANCED)
		);
		assertEquals(BundleType.LIFE, result.getRecommendedBundle(local.getMemberId()));
		assertEquals(BundleType.CHAOS, result.getRecommendedBundle(mate.getMemberId()));
	}

	@Test
	void manuallyCyclingHubMemberToGimInheritsLocalGimGroup()
	{
		PartySupplyCoordinator coordinator = new PartySupplyCoordinator(null);
		coordinator.setLocalGimRoster("Four Elders", Collections.emptySet());
		coordinator.updateLocalInventory(
			"Elder Yaya",
			AccountSharingType.GIM,
			"Four Elders",
			true,
			SupplyVector.EMPTY,
			SupplyVector.EMPTY,
			false,
			false,
			477,
			false
		);
		coordinator.handlePartyDataUpdate(888L, "UnlistedMate", new Item[]{new Item(ItemID._4DOSEPOTIONOFSARADOMIN, 1)}, null);

		// Cycle Main -> GIM manually
		coordinator.cycleMemberAccountType(888L);
		PlayerSupplyState mate = coordinator.getOrderedMembers().get(1);
		assertEquals(AccountSharingType.GIM, mate.getEffectiveAccountType());
		assertEquals("Four Elders", mate.getGimGroupName());
		assertTrue(coordinator.getOrderedMembers().get(0).canDropTo(mate));
	}
}
