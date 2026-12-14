package com.toapartysuppliesoptimizer.party;

import com.toapartysuppliesoptimizer.model.AccountSharingType;
import com.toapartysuppliesoptimizer.model.PlayerSupplyState;
import com.toapartysuppliesoptimizer.model.SupplyType;
import com.toapartysuppliesoptimizer.model.SupplyVector;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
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
}
