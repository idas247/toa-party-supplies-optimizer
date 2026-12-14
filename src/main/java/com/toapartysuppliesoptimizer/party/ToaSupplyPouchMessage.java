package com.toapartysuppliesoptimizer.party;

import com.toapartysuppliesoptimizer.model.AccountSharingType;
import com.toapartysuppliesoptimizer.model.SupplyVector;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import net.runelite.client.party.messages.PartyMemberMessage;

/**
 * Lightweight ToA-only supplement to RuneLite's core {@code PartyDataService} (Hub Party Panel).
 *
 * <p>Main inventory, worn gear (Sun Keris), and display name are synced exclusively via
 * {@code PartyDataService}; this message only carries ToA-specific state that {@code PartyData}
 * does not expose: closed ToA Supply Pouch contents (container 810), OSRS account sharing type
 * (Main / GIM + GIM group / Ironman), and raid presence.</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class ToaSupplyPouchMessage extends PartyMemberMessage
{
	private int[] pouchDoses;
	private int accountTypeOrdinal;
	private String gimGroupName;
	private boolean inRaid;
	private int worldId;

	public AccountSharingType toAccountSharingType()
	{
		return AccountSharingType.fromOrdinalSafe(accountTypeOrdinal);
	}

	public SupplyVector toPouchVector()
	{
		return SupplyVector.fromArray(pouchDoses);
	}
}
