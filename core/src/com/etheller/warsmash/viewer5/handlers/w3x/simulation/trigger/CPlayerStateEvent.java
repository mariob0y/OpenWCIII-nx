package com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger;

import com.etheller.interpreter.ast.scope.GlobalScope;
import com.etheller.interpreter.ast.scope.trigger.Trigger;
import com.etheller.interpreter.ast.scope.variableevent.CLimitOp;
import com.etheller.interpreter.ast.scope.variableevent.VariableEvent;
import com.etheller.warsmash.parsers.jass.scope.CommonTriggerExecutionScope;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayer;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerState;

/**
 * A TriggerRegisterPlayerStateEvent registration: watches one player state and
 * fires when the state's value starts satisfying the limit comparison.
 *
 * <p>
 * Not on every tick while the value stays matching. warsmash-nx: but on every change to a matching value,
 * not only on the rising edge. The Founding of Durotar's AI top-ups need it: OrcX02_06 registers "gold <= 1000
 * -> add 1000" while the AI players hold 500, then sets them to 750; with a rising edge only, the AIs were
 * never topped up (their gold stays at or under 1000 as they spend it).
 */
public class CPlayerStateEvent extends VariableEvent {
	private final GlobalScope globalScope;
	private final CPlayer player;
	private final CPlayerState state;
	private double lastValue = Double.NaN;

	public CPlayerStateEvent(final GlobalScope globalScope, final Trigger trigger, final CPlayer player,
			final CPlayerState state, final CLimitOp limitOp, final double limitval) {
		super(trigger, limitOp, limitval);
		this.globalScope = globalScope;
		this.player = player;
		this.state = state;
	}

	public CPlayer getPlayer() {
		return this.player;
	}

	public void update(final CSimulation simulation) {
		if (this.player == null) {
			return;
		}
		final double value = this.player.getPlayerState(simulation, this.state);
		if ((value != this.lastValue) && isMatching(value)) {
			fire();
		}
		this.lastValue = value;
	}

	/**
	 * Records the current value without firing, so a registration made while
	 * the state already satisfies the limit does not fire on its first tick.
	 * Retail fires on state changes, not on registration.
	 */
	public void captureInitial(final CSimulation simulation) {
		if (this.player != null) {
			this.lastValue = this.player.getPlayerState(simulation, this.state);
		}
	}

	private void fire() {
		final CommonTriggerExecutionScope eventScope = CommonTriggerExecutionScope.playerStateScope(
				JassGameEventsWar3.EVENT_PLAYER_STATE_LIMIT, getTrigger(), this.player, this.state);
		this.globalScope.queueTrigger(null, null, getTrigger(), eventScope, eventScope);
	}
}
