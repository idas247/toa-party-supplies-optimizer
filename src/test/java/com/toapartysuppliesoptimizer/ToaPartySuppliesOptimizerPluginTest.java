package com.toapartysuppliesoptimizer;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

public class ToaPartySuppliesOptimizerPluginTest
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(ToaPartySuppliesOptimizerPlugin.class);
		RuneLite.main(args);
	}
}
