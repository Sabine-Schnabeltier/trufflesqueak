/*
 * Copyright (c) 2026 Software Architecture Group, Hasso Plattner Institute
 * Copyright (c) 2026 Oracle and/or its affiliates
 *
 * Licensed under the MIT License.
 */
package de.hpi.swa.trufflesqueak.model;

import de.hpi.swa.trufflesqueak.exceptions.PrimitiveFailed;
import de.hpi.swa.trufflesqueak.image.SqueakImageContext;
import de.hpi.swa.trufflesqueak.model.layout.ObjectLayouts.CONTEXT;
import de.hpi.swa.trufflesqueak.model.layout.ObjectLayouts.METACLASS;

/**
 * Stateless per-format allocator cached on {@link ClassObject} to move Spur format decoding and
 * special-class checks out of the interpreted allocation path.
 */
public abstract class AbstractInstanceAllocator {

    /**
     * Instantiates {@code cls} without indexable fields (primitive 70 / {@code basicNew}). Fails by
     * default for immediates, {@code CompiledMethod}, unused formats, and {@code Float}.
     */
    public AbstractSqueakObjectWithHash newInstance(@SuppressWarnings("unused") final ClassObject cls) {
        throw PrimitiveFailed.throwBadReceiverInInterpreter();
    }

    /**
     * Instantiates {@code cls} with {@code extraSize} indexable fields (primitive 71 /
     * {@code basicNew:}). Fixed-size classes accept {@code extraSize == 0}; immediates,
     * {@code CompiledMethod}, unused formats, and non-zero sizes on fixed-size classes fail.
     */
    public AbstractSqueakObjectWithHash newInstance(@SuppressWarnings("unused") final ClassObject cls, @SuppressWarnings("unused") final int extraSize) {
        throw PrimitiveFailed.throwBadReceiverInInterpreter();
    }

    static AbstractInstanceAllocator forClass(final ClassObject cls) {
        final int instSpec = cls.getInstanceSpecification();
        final SqueakImageContext image = cls.getImage();
        return switch (instSpec) {
            case 0 -> EmptyAllocator.INSTANCE;
            case 1 -> {
                if (cls.instancesAreClasses()) {
                    yield ClassAllocator.INSTANCE;
                } else {
                    assert !image.isMetaClass(cls) : "Metaclass must be marked as instantiating classes";
                    yield PointersAllocator.INSTANCE;
                }
            }
            case 2 -> ArrayAllocator.INSTANCE;
            case 3 -> {
                if (image.isMethodContextClass(cls)) {
                    yield ContextAllocator.INSTANCE;
                } else if (image.isBlockClosureClass(cls)) {
                    yield BlockClosureAllocator.INSTANCE;
                } else if (image.isFullBlockClosureClass(cls)) {
                    yield FullBlockClosureAllocator.INSTANCE;
                } else {
                    yield VariablePointersAllocator.INSTANCE;
                }
            }
            case 4 -> WeakVariablePointersAllocator.INSTANCE;
            case 5 -> EphemeronAllocator.INSTANCE;
            case 9 -> NativeLongsAllocator.INSTANCE;
            case 10 -> image.isFloatClass(cls) ? FloatAllocator.INSTANCE : NativeIntsAllocator.INSTANCE;
            case 12 -> NativeShortsAllocator.INSTANCE;
            default -> (16 <= instSpec && instSpec < 24)
                    ? NativeBytesAllocator.INSTANCE
                    : FailingAllocator.INSTANCE;
        };
    }

    private abstract static class AbstractFixedInstanceAllocator extends AbstractInstanceAllocator {
        @Override
        public final AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            if (extraSize == 0) {
                return newInstance(cls);
            }
            throw PrimitiveFailed.throwBadReceiverInInterpreter();
        }
    }

    private abstract static class AbstractVariableInstanceAllocator extends AbstractInstanceAllocator {
        @Override
        public final AbstractSqueakObjectWithHash newInstance(final ClassObject cls) {
            return newInstance(cls, 0);
        }
    }

    /** Immediate classes, unused formats, and compiled methods (created with primitive 79). */
    private static final class FailingAllocator extends AbstractInstanceAllocator {
        static final FailingAllocator INSTANCE = new FailingAllocator();

        private FailingAllocator() {
        }
    }

    static final class EmptyAllocator extends AbstractFixedInstanceAllocator {
        static final EmptyAllocator INSTANCE = new EmptyAllocator();

        private EmptyAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls) {
            return new EmptyObject(cls);
        }
    }

    static final class PointersAllocator extends AbstractFixedInstanceAllocator {
        static final PointersAllocator INSTANCE = new PointersAllocator();

        private PointersAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls) {
            return new PointersObject(cls, cls.getLayout());
        }
    }

    private static final class ClassAllocator extends AbstractFixedInstanceAllocator {
        static final ClassAllocator INSTANCE = new ClassAllocator();

        private ClassAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls) {
            final SqueakImageContext image = cls.getImage();
            final boolean isMetaClass = image.isMetaClass(cls);
            assert !isMetaClass || cls.getBasicInstanceSize() == METACLASS.INST_SIZE;
            return new ClassObject(image, cls, isMetaClass ? METACLASS.INST_SIZE : cls.getBasicInstanceSize() + METACLASS.INST_SIZE);
        }
    }

    private static final class EphemeronAllocator extends AbstractFixedInstanceAllocator {
        static final EphemeronAllocator INSTANCE = new EphemeronAllocator();

        private EphemeronAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls) {
            return new EphemeronObject(cls.getImage(), cls, cls.getLayout());
        }
    }

    static final class ArrayAllocator extends AbstractVariableInstanceAllocator {
        static final ArrayAllocator INSTANCE = new ArrayAllocator();

        private ArrayAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            assert cls.getBasicInstanceSize() == 0;
            return ArrayObject.createEmptyStrategy(cls, extraSize);
        }
    }

    private static final class ContextAllocator extends AbstractVariableInstanceAllocator {
        static final ContextAllocator INSTANCE = new ContextAllocator();

        private ContextAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            assert cls.getBasicInstanceSize() == CONTEXT.INST_SIZE;
            return new ContextObject(extraSize);
        }
    }

    private static final class BlockClosureAllocator extends AbstractVariableInstanceAllocator {
        static final BlockClosureAllocator INSTANCE = new BlockClosureAllocator();

        private BlockClosureAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(@SuppressWarnings("unused") final ClassObject cls, final int extraSize) {
            return new BlockClosureObject(true, extraSize);
        }
    }

    private static final class FullBlockClosureAllocator extends AbstractVariableInstanceAllocator {
        static final FullBlockClosureAllocator INSTANCE = new FullBlockClosureAllocator();

        private FullBlockClosureAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(@SuppressWarnings("unused") final ClassObject cls, final int extraSize) {
            return new BlockClosureObject(false, extraSize);
        }
    }

    private static final class VariablePointersAllocator extends AbstractVariableInstanceAllocator {
        static final VariablePointersAllocator INSTANCE = new VariablePointersAllocator();

        private VariablePointersAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            return new VariablePointersObject(cls, cls.getLayout(), extraSize);
        }
    }

    private static final class WeakVariablePointersAllocator extends AbstractVariableInstanceAllocator {
        static final WeakVariablePointersAllocator INSTANCE = new WeakVariablePointersAllocator();

        private WeakVariablePointersAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            return new WeakVariablePointersObject(cls, cls.getLayout(), extraSize);
        }
    }

    private static final class NativeLongsAllocator extends AbstractVariableInstanceAllocator {
        static final NativeLongsAllocator INSTANCE = new NativeLongsAllocator();

        private NativeLongsAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            assert cls.getBasicInstanceSize() == 0;
            return NativeObject.newNativeLongs(cls, extraSize);
        }
    }

    private static final class FloatAllocator extends AbstractInstanceAllocator {
        static final FloatAllocator INSTANCE = new FloatAllocator();

        private FloatAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(@SuppressWarnings("unused") final ClassObject cls, final int extraSize) {
            if (extraSize != 2) {
                throw PrimitiveFailed.throwBadReceiverInInterpreter();
            }
            return new FloatObject();
        }
    }

    static final class NativeIntsAllocator extends AbstractVariableInstanceAllocator {
        static final NativeIntsAllocator INSTANCE = new NativeIntsAllocator();

        private NativeIntsAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            assert cls.getBasicInstanceSize() == 0;
            return NativeObject.newNativeInts(cls, extraSize);
        }
    }

    private static final class NativeShortsAllocator extends AbstractVariableInstanceAllocator {
        static final NativeShortsAllocator INSTANCE = new NativeShortsAllocator();

        private NativeShortsAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            assert cls.getBasicInstanceSize() == 0;
            return NativeObject.newNativeShorts(cls, extraSize);
        }
    }

    static final class NativeBytesAllocator extends AbstractVariableInstanceAllocator {
        static final NativeBytesAllocator INSTANCE = new NativeBytesAllocator();

        private NativeBytesAllocator() {
        }

        @Override
        public AbstractSqueakObjectWithHash newInstance(final ClassObject cls, final int extraSize) {
            assert cls.getBasicInstanceSize() == 0;
            return NativeObject.newNativeBytes(cls, extraSize);
        }
    }
}
