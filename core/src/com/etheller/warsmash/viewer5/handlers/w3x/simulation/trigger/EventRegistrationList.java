package com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger;

import java.util.ArrayList;
import java.util.Iterator;

/**
 * The trigger registrations of one event type on a widget, player or the game. Event triggers run
 * synchronously while their event is dispatched, so a trigger action may register or destroy triggers of the
 * same event type (e.g. {@code DestroyTrigger(GetTriggeringTrigger())} in a death handler) while the list is
 * being walked. Iteration therefore walks a snapshot taken when it starts: registrations made during dispatch
 * see the next event, as in Warcraft III, and removals never break the walk.
 */
public final class EventRegistrationList<E> extends ArrayList<E> {
	private static final long serialVersionUID = 1L;

	@Override
	public Iterator<E> iterator() {
		return new ArrayList<>(this).iterator();
	}
}
