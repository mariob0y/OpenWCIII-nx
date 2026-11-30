package com.etheller.interpreter.ast.value.visitor;

import com.etheller.interpreter.ast.value.ArrayJassValue;
import com.etheller.interpreter.ast.value.BooleanJassValue;
import com.etheller.interpreter.ast.value.CodeJassValue;
import com.etheller.interpreter.ast.value.DummyJassValue;
import com.etheller.interpreter.ast.value.HandleJassValue;
import com.etheller.interpreter.ast.value.IntegerJassValue;
import com.etheller.interpreter.ast.value.JassValue;
import com.etheller.interpreter.ast.value.JassValueVisitor;
import com.etheller.interpreter.ast.value.RealJassValue;
import com.etheller.interpreter.ast.value.StaticStructTypeJassValue;
import com.etheller.interpreter.ast.value.StringJassValue;
import com.etheller.interpreter.ast.value.StructJassValue;

public class ObjectJassValueVisitor<T> implements JassValueVisitor<T> {
	private static final ObjectJassValueVisitor<?> INSTANCE = new ObjectJassValueVisitor<Object>();

	@SuppressWarnings("unchecked")
	public static <V> ObjectJassValueVisitor<V> getInstance() {
		return (ObjectJassValueVisitor<V>) INSTANCE;
	}

	@Override
	public T accept(final IntegerJassValue value) {
		return null;
	}

	@Override
	public T accept(final RealJassValue value) {
		return null;
	}

	@Override
	public T accept(final BooleanJassValue value) {
		return null;
	}

	@Override
	public T accept(final StringJassValue value) {
		return null;
	}

	@Override
	public T accept(final CodeJassValue value) {
		return null;
	}

	@Override
	public T accept(final ArrayJassValue value) {
		return null;
	}

	@Override
	@SuppressWarnings("unchecked")
	public T accept(final HandleJassValue value) {
		final Object javaValue = value.getJavaValue();
		if ((javaValue instanceof com.etheller.interpreter.ast.value.RemovableJassHandle)
				&& ((com.etheller.interpreter.ast.value.RemovableJassHandle) javaValue).isJassHandleRemoved()) {
			return null;
		}
		return (T) javaValue;
	}

	@Override
	public T accept(final DummyJassValue value) {
		return null;
	}

	@Override
	public T accept(final StructJassValue value) {
		final JassValue superValue = value.getSuperValue();
		if (superValue != null) {
			return superValue.visit(this);
		}
		return null;
	}

	@Override
	public T accept(final StaticStructTypeJassValue value) {
		return null;
	}
}
