package com.toapartysupplyoptimizer;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class ToaPartySupplyOptimizerPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(ToaPartySupplyOptimizerPlugin.class);
		RuneLite.main(args);
	}
}
