package com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.vision;

import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation;

public interface CFogModifierJass {
	void setEnabled(boolean flag);

	void destroy(CSimulation game);

	/**
	 * Applies the modifier to its player's fog now instead of at the next vision update: in retail
	 * FogModifierStart makes the area visible in the same call (parity suite campaign_natives).
	 */
	void applyNow(CSimulation game);
}
