package com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.item.shop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import com.etheller.warsmash.util.War3ID;

/** warsmash-nx: the marketplace's item-type slots (Blizzard.j InitNeutralBuildings: SetAllItemTypeSlots(11)). */
class CAbilitySellItemsSlotsTest {
	private static War3ID item(final int i) {
		return War3ID.fromString(String.format("I%03d", i));
	}

	@Test
	void fullShopTakesNoNewTypeUntilOneIsBought() {
		final CAbilitySellItems market = new CAbilitySellItems(1, new ArrayList<>());
		for (int i = 0; i < 20; i++) {
			market.addItemToStock(item(i), 1, 1, 11);
		}
		assertEquals(11, market.getItemsSold().size());
		assertTrue(!market.getItemsSold().contains(item(11)));
		// a type it already sells is restocked, not refused
		market.addItemToStock(item(3), 1, 1, 11);
		assertEquals(11, market.getItemsSold().size());
		// RemovePurchasedItem frees the slot
		market.removeItemFromStock(item(0));
		market.addItemToStock(item(15), 1, 1, 11);
		assertTrue(market.getItemsSold().contains(item(15)));
		assertEquals(11, market.getItemsSold().size());
	}

	@Test
	void noLimitByDefaultAndShopLimitWins() {
		final CAbilitySellItems shop = new CAbilitySellItems(2, new ArrayList<>());
		for (int i = 0; i < 14; i++) {
			shop.addItemToStock(item(i), 1, 1);
		}
		assertEquals(14, shop.getItemsSold().size());
		final CAbilitySellItems small = new CAbilitySellItems(3, new ArrayList<>());
		small.setTypeSlots(2);
		for (int i = 0; i < 5; i++) {
			small.addItemToStock(item(i), 1, 1, 11);
		}
		assertEquals(2, small.getItemsSold().size());
	}
}
