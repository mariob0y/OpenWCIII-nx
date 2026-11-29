package com.etheller.warsmash.viewer5.handlers.w3x.ui.dialog;

import java.util.ArrayList;
import java.util.List;

/**
 * Leaderboard state used by campaign/script natives. Rendering is handled by
 * {@code MeleeUI} from the item list when displayed.
 */
public class CLeaderboard {
	private String label = "";
	private boolean displayed;
	// LeaderboardSetStyle (warsmash-nx): Durotar's boards show only their item names (no title, no values)
	private boolean showLabel = true;
	private boolean showNames = true;
	private boolean showValues = true;
	private boolean showIcons = true;
	private final List<Item> items = new ArrayList<>();

	public static final class Item {
		public String label;
		public int value;
		public int playerIndex;

		public Item(final String label, final int value, final int playerIndex) {
			this.label = label != null ? label : "";
			this.value = value;
			this.playerIndex = playerIndex;
		}
	}

	public String getLabel() {
		return this.label;
	}

	public void setLabel(final String label) {
		this.label = label != null ? label : "";
	}

	public void setStyle(final boolean showLabel, final boolean showNames, final boolean showValues,
			final boolean showIcons) {
		this.showLabel = showLabel;
		this.showNames = showNames;
		this.showValues = showValues;
		this.showIcons = showIcons;
	}

	public boolean isShowLabel() {
		return this.showLabel;
	}

	public boolean isShowNames() {
		return this.showNames;
	}

	public boolean isShowValues() {
		return this.showValues;
	}

	public boolean isShowIcons() {
		return this.showIcons;
	}

	/** The text the overlay shows: the title (when shown and set), then a line per item. */
	public String toDisplayText() {
		final StringBuilder text = new StringBuilder();
		if (this.showLabel && !this.label.isEmpty() && !"(null)".equals(this.label)) {
			text.append(this.label);
		}
		for (final Item item : this.items) {
			final StringBuilder line = new StringBuilder();
			if (this.showNames) {
				line.append(item.label);
			}
			if (this.showValues) {
				if (line.length() > 0) {
					line.append(": ");
				}
				line.append(item.value);
			}
			if (line.length() > 0) {
				if (text.length() > 0) {
					text.append('\n');
				}
				text.append(line);
			}
		}
		return text.toString();
	}

	public boolean isDisplayed() {
		return this.displayed;
	}

	public void setDisplayed(final boolean displayed) {
		this.displayed = displayed;
	}

	public List<Item> getItems() {
		return this.items;
	}

	public int getItemCount() {
		return this.items.size();
	}

	public void addItem(final String itemLabel, final int value, final int playerIndex) {
		this.items.add(new Item(itemLabel, value, playerIndex));
	}

	public void removeItem(final int index) {
		if ((index >= 0) && (index < this.items.size())) {
			this.items.remove(index);
		}
	}

	public void clear() {
		this.items.clear();
	}

	public boolean hasPlayerItem(final int playerIndex) {
		return indexOfPlayer(playerIndex) >= 0;
	}

	/**
	 * Removes the first row belonging to the given player, matching the retail
	 * behavior of LeaderboardRemovePlayerItem.
	 *
	 * @return true if a row was removed
	 */
	public boolean removePlayerItem(final int playerIndex) {
		final int index = indexOfPlayer(playerIndex);
		if (index < 0) {
			return false;
		}
		this.items.remove(index);
		return true;
	}

	public int indexOfPlayer(final int playerIndex) {
		for (int i = 0; i < this.items.size(); i++) {
			if (this.items.get(i).playerIndex == playerIndex) {
				return i;
			}
		}
		return -1;
	}

	public void setItemValue(final int index, final int value) {
		if ((index >= 0) && (index < this.items.size())) {
			this.items.get(index).value = value;
		}
	}

	public void setItemLabel(final int index, final String itemLabel) {
		if ((index >= 0) && (index < this.items.size())) {
			this.items.get(index).label = itemLabel != null ? itemLabel : "";
		}
	}
}
