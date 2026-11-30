package com.etheller.interpreter.ast.value;

/**
 * A handle the game can take away for good (a unit RemoveUnit took out, once its tick ended). Warcraft III then
 * frees the handle: natives given a variable that still holds it see null, while comparisons with the variable
 * still work (parity suite unit_removal: GetUnitTypeId 0, GetWidgetLife 0, IsUnitHidden false).
 */
public interface RemovableJassHandle {
	boolean isJassHandleRemoved();
}
