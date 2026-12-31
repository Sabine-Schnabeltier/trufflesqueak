/*
 * Copyright (c) 2017-2027 Software Architecture Group, Hasso Plattner Institute
 * Copyright (c) 2021-2027 Oracle and/or its affiliates
 *
 * Licensed under the MIT License.
 */
package de.hpi.swa.trufflesqueak.nodes.accessing;

import com.oracle.truffle.api.dsl.Bind;
import com.oracle.truffle.api.dsl.Cached;
import com.oracle.truffle.api.dsl.Cached.Exclusive;
import com.oracle.truffle.api.dsl.Cached.Shared;
import com.oracle.truffle.api.dsl.GenerateCached;
import com.oracle.truffle.api.dsl.GenerateInline;
import com.oracle.truffle.api.dsl.GenerateUncached;
import com.oracle.truffle.api.dsl.ImportStatic;
import com.oracle.truffle.api.dsl.NeverDefault;
import com.oracle.truffle.api.dsl.Specialization;
import com.oracle.truffle.api.nodes.Node;
import com.oracle.truffle.api.profiles.InlinedBranchProfile;
import com.oracle.truffle.api.profiles.InlinedConditionProfile;

import de.hpi.swa.trufflesqueak.model.ArrayObject;
import de.hpi.swa.trufflesqueak.model.BooleanObject;
import de.hpi.swa.trufflesqueak.model.NilObject;
import de.hpi.swa.trufflesqueak.nodes.AbstractNode;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodesFactory.ArrayObjectCopyIntoObjectArrayNodeGen;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodesFactory.ArrayObjectReadNodeGen;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodesFactory.ArrayObjectSizeNodeGen;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodesFactory.ArrayObjectToObjectArrayCopyNodeGen;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodesFactory.ArrayObjectWriteNodeGen;
import de.hpi.swa.trufflesqueak.util.ArrayUtils;
import de.hpi.swa.trufflesqueak.util.FrameAccess;

public final class ArrayObjectNodes {

    @GenerateInline
    @GenerateUncached
    @GenerateCached(false)
    public abstract static class ArrayObjectReadNode extends AbstractNode {

        public static ArrayObjectReadNode getUncached() {
            return ArrayObjectReadNodeGen.getUncached();
        }

        public abstract Object execute(Node node, ArrayObject obj, long index);

        public static final Object executeUncached(final ArrayObject obj, final long index) {
            return getUncached().execute(null, obj, index);
        }

        @Specialization(guards = "obj.isObjectType()")
        protected static final Object doArrayOfObjects(final ArrayObject obj, final long index) {
            assert obj.getObject(index) != null : "Unexpected `null` value";
            return obj.getObject(index);
        }

        @Specialization(guards = "obj.isLongType()")
        protected static final long doPackedLongs(final ArrayObject obj, final long index) {
            return obj.getLong(index);
        }

        @Specialization(guards = "obj.isPartiallyEmptyLongType()")
        protected static final Object doPartiallyEmptyLongs(final Node node, final ArrayObject obj, final long index,
                        @Exclusive @Cached final InlinedConditionProfile contiguousProfile,
                        @Exclusive @Cached final InlinedConditionProfile hitOrNilProfile) {
            return obj.getPartiallyEmptyLongStorage().read(index, contiguousProfile, hitOrNilProfile, node);
        }

        @Specialization(guards = "obj.isDoubleType()")
        protected static final double doPackedDoubles(final ArrayObject obj, final long index) {
            return obj.getDouble(index);
        }

        @Specialization(guards = "obj.isPartiallyEmptyDoubleType()")
        protected static final Object doPartiallyEmptyDoubles(final Node node, final ArrayObject obj, final long index,
                        @Exclusive @Cached final InlinedConditionProfile contiguousProfile,
                        @Exclusive @Cached final InlinedConditionProfile hitOrNilProfile) {
            return obj.getPartiallyEmptyDoubleStorage().read(index, contiguousProfile, hitOrNilProfile, node);
        }

        @Specialization(guards = "obj.isBooleanType()")
        protected static final Object doArrayOfBooleans(final Node node, final ArrayObject obj, final long index,
                        @Exclusive @Cached final InlinedConditionProfile falseProfile,
                        @Exclusive @Cached final InlinedConditionProfile trueProfile) {
            final byte value = obj.getByte(index);
            if (falseProfile.profile(node, value == ArrayObject.BOOLEAN_FALSE_TAG)) {
                return BooleanObject.FALSE;
            } else if (trueProfile.profile(node, value == ArrayObject.BOOLEAN_TRUE_TAG)) {
                return BooleanObject.TRUE;
            } else {
                assert value == ArrayObject.BOOLEAN_NIL_TAG;
                return NilObject.SINGLETON;
            }
        }

        @Specialization(guards = "obj.isEmptyType()")
        protected static final NilObject doEmptyArray(final ArrayObject obj, final long index) {
            assert 0 <= index && index < obj.getEmptyLength() : "Unexpected index: " + index;
            return NilObject.SINGLETON;
        }
    }

    @GenerateInline
    @GenerateCached(false)
    public abstract static class ArrayObjectShallowCopyNode extends AbstractNode {

        public abstract ArrayObject execute(Node node, ArrayObject obj);

        @Specialization(guards = "obj.isObjectType()")
        protected static final ArrayObject doArrayOfObjects(final ArrayObject obj) {
            return new ArrayObject(obj, obj.getObjectStorage().clone());
        }

        @Specialization(guards = "obj.isEmptyType()")
        protected static final ArrayObject doEmptyArray(final ArrayObject obj) {
            return new ArrayObject(obj, obj.getEmptyStorage());
        }

        @Specialization(guards = "obj.isLongType()")
        protected static final ArrayObject doPackedLongs(final ArrayObject obj) {
            return new ArrayObject(obj, obj.getLongStorage().clone());
        }

        @Specialization(guards = "obj.isPartiallyEmptyLongType()")
        protected static final ArrayObject doPartiallyEmptyLongs(final ArrayObject obj) {
            return new ArrayObject(obj, obj.getPartiallyEmptyLongStorage().copy());
        }

        @Specialization(guards = "obj.isDoubleType()")
        protected static final ArrayObject doPackedDoubles(final ArrayObject obj) {
            return new ArrayObject(obj, obj.getDoubleStorage().clone());
        }

        @Specialization(guards = "obj.isPartiallyEmptyDoubleType()")
        protected static final ArrayObject doPartiallyEmptyDoubles(final ArrayObject obj) {
            return new ArrayObject(obj, obj.getPartiallyEmptyDoubleStorage().copy());
        }

        @Specialization(guards = "obj.isBooleanType()")
        protected static final ArrayObject doArrayOfBooleans(final ArrayObject obj) {
            return new ArrayObject(obj, obj.getBooleanStorage().clone());
        }
    }

    @GenerateInline
    @GenerateUncached
    @GenerateCached(true)
    public abstract static class ArrayObjectSizeNode extends AbstractNode {

        public static ArrayObjectSizeNode getUncached() {
            return ArrayObjectSizeNodeGen.getUncached();
        }

        public abstract int execute(Node node, ArrayObject obj);

        public static final int executeUncached(final ArrayObject obj) {
            return ArrayObjectSizeNodeGen.getUncached().execute(null, obj);
        }

        @Specialization(guards = "obj.isObjectType()")
        protected static final int doArrayObjectOfObjects(final ArrayObject obj) {
            return obj.getObjectLength();
        }

        @Specialization(guards = "obj.isLongType()")
        protected static final int doPackedLongs(final ArrayObject obj) {
            return obj.getLongLength();
        }

        @Specialization(guards = "obj.isPartiallyEmptyLongType()")
        protected static final int doPartiallyEmptyLongs(final ArrayObject obj) {
            return obj.getPartiallyEmptyLongLength();
        }

        @Specialization(guards = "obj.isEmptyType()")
        protected static final int doEmptyArrayObject(final ArrayObject obj) {
            return obj.getEmptyLength();
        }

        @Specialization(guards = "obj.isDoubleType()")
        protected static final int doPackedDoubles(final ArrayObject obj) {
            return obj.getDoubleLength();
        }

        @Specialization(guards = "obj.isPartiallyEmptyDoubleType()")
        protected static final int doPartiallyEmptyDoubles(final ArrayObject obj) {
            return obj.getPartiallyEmptyDoubleLength();
        }

        @Specialization(guards = "obj.isBooleanType()")
        protected static final int doArrayObjectOfBooleans(final ArrayObject obj) {
            return obj.getBooleanLength();
        }
    }

    @GenerateInline
    @GenerateUncached
    @GenerateCached(false)
    public abstract static class ArrayObjectToObjectArrayCopyNode extends AbstractNode {

        public abstract Object[] execute(Node node, ArrayObject obj);

        public static final Object[] executeUncached(final ArrayObject obj) {
            return ArrayObjectToObjectArrayCopyNodeGen.getUncached().execute(null, obj);
        }

        @Specialization(guards = "obj.isObjectType()")
        protected static final Object[] doArrayOfObjects(final ArrayObject obj) {
            return obj.getObjectStorage();
        }

        @Specialization(guards = "obj.isEmptyType()")
        protected static final Object[] doEmptyArray(final ArrayObject obj) {
            return ArrayUtils.withAll(obj.getEmptyLength(), NilObject.SINGLETON);
        }

        @Specialization(guards = "obj.isBooleanType()")
        protected static final Object[] doArrayOfBooleans(final Node node, final ArrayObject obj,
                        @Cached final InlinedBranchProfile isNilTagProfile) {
            final byte[] booleans = obj.getBooleanStorage();
            final int length = booleans.length;
            final Object[] objects = new Object[length];
            for (int i = 0; i < length; i++) {
                objects[i] = ArrayObject.toObjectFromBoolean(booleans[i], isNilTagProfile, node);
            }
            return objects;
        }

        @Specialization(guards = "obj.isLongType()")
        protected static final Object[] doPackedLongs(final ArrayObject obj) {
            final long[] longs = obj.getLongStorage();
            final int length = longs.length;
            final Object[] objects = new Object[length];
            for (int i = 0; i < length; i++) {
                objects[i] = longs[i];
            }
            return objects;
        }

        @Specialization(guards = "obj.isPartiallyEmptyLongType()")
        protected static final Object[] doPartiallyEmptyLongs(final Node node, final ArrayObject obj,
                        @Shared("contiguousProfile") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("isNilTagProfile") @Cached final InlinedConditionProfile isNilTagProfile) {
            return obj.getPartiallyEmptyLongStorage().toObjectArray(contiguousProfile, isNilTagProfile, node);
        }

        @Specialization(guards = "obj.isDoubleType()")
        protected static final Object[] doPackedDoubles(final ArrayObject obj) {
            final double[] doubles = obj.getDoubleStorage();
            final int length = doubles.length;
            final Object[] objects = new Object[length];
            for (int i = 0; i < length; i++) {
                objects[i] = doubles[i];
            }
            return objects;
        }

        @Specialization(guards = "obj.isPartiallyEmptyDoubleType()")
        protected static final Object[] doPartiallyEmptyDoubles(final Node node, final ArrayObject obj,
                        @Shared("contiguousProfile") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("isNilTagProfile") @Cached final InlinedConditionProfile isNilTagProfile) {
            return obj.getPartiallyEmptyDoubleStorage().toObjectArray(contiguousProfile, isNilTagProfile, node);
        }
    }

    public abstract static class ArrayObjectCopyIntoObjectArrayNode extends AbstractNode {
        private final int offset;

        public ArrayObjectCopyIntoObjectArrayNode(final int offset) {
            this.offset = offset;
        }

        @NeverDefault
        public static ArrayObjectCopyIntoObjectArrayNode create(final int offset) {
            return ArrayObjectCopyIntoObjectArrayNodeGen.create(offset);
        }

        @NeverDefault
        public static ArrayObjectCopyIntoObjectArrayNode createForFrameArguments() {
            return create(FrameAccess.getArgumentStartIndex());
        }

        public abstract void execute(Object[] target, ArrayObject obj);

        @Specialization(guards = "obj.isObjectType()")
        protected final void doArrayOfObjects(final Object[] target, final ArrayObject obj) {
            ArrayUtils.arraycopy(obj.getObjectStorage(), 0, target, offset, obj.getObjectLength());
        }

        @Specialization(guards = "obj.isEmptyType()")
        protected final void doEmptyArray(final Object[] target, final ArrayObject obj) {
            ArrayUtils.fill(target, offset, offset + obj.getEmptyLength(), NilObject.SINGLETON);
        }

        @Specialization(guards = "obj.isBooleanType()")
        protected final void doArrayOfBoolean(final Object[] target, final ArrayObject obj,
                        @Bind final Node node,
                        @Cached final InlinedBranchProfile isNilTagProfile) {
            final byte[] booleans = obj.getBooleanStorage();
            for (int i = 0; i < booleans.length; i++) {
                target[offset + i] = ArrayObject.toObjectFromBoolean(booleans[i], isNilTagProfile, node);
            }
        }

        @Specialization(guards = "obj.isLongType()")
        protected final void doPackedLongs(final Object[] target, final ArrayObject obj) {
            final long[] longs = obj.getLongStorage();
            for (int i = 0; i < longs.length; i++) {
                target[offset + i] = longs[i];
            }
        }

        @Specialization(guards = "obj.isPartiallyEmptyLongType()")
        protected final void doPartiallyEmptyLongs(final Object[] target, final ArrayObject obj,
                        @Bind final Node node,
                        @Shared("contiguousProfile") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("isNilTagProfile") @Cached final InlinedConditionProfile isNilTagProfile) {
            obj.getPartiallyEmptyLongStorage().copyIntoObjectArray(target, offset, contiguousProfile, isNilTagProfile, node);
        }

        @Specialization(guards = "obj.isDoubleType()")
        protected final void doPackedDoubles(final Object[] target, final ArrayObject obj) {
            final double[] doubles = obj.getDoubleStorage();
            for (int i = 0; i < doubles.length; i++) {
                target[offset + i] = doubles[i];
            }
        }

        @Specialization(guards = "obj.isPartiallyEmptyDoubleType()")
        protected final void doPartiallyEmptyDoubles(final Object[] target, final ArrayObject obj,
                        @Bind final Node node,
                        @Shared("contiguousProfile") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("isNilTagProfile") @Cached final InlinedConditionProfile isNilTagProfile) {
            obj.getPartiallyEmptyDoubleStorage().copyIntoObjectArray(target, offset, contiguousProfile, isNilTagProfile, node);
        }
    }

    @GenerateInline
    @GenerateUncached
    @ImportStatic(ArrayObject.class)
    public abstract static class ArrayObjectWriteNode extends AbstractNode {

        @NeverDefault
        public static ArrayObjectWriteNode create() {
            return ArrayObjectWriteNodeGen.create();
        }

        public static ArrayObjectWriteNode getUncached() {
            return ArrayObjectWriteNodeGen.getUncached();
        }

        public static final void executeUncached(final ArrayObject obj, final long index, final Object value) {
            getUncached().execute(null, obj, index, value);
        }

        public abstract void execute(Node node, ArrayObject obj, long index, Object value);

        /* --- Object[] --- */

        @Specialization(guards = "obj.isObjectType()")
        protected static final void doArrayOfObjects(final ArrayObject obj, final long index, final Object value) {
            obj.setObject(index, value);
        }

        /* --- Empty --- */

        @Specialization(guards = "obj.isEmptyType()")
        protected static final void doEmptyArray(final ArrayObject obj, final long index, @SuppressWarnings("unused") final NilObject value) {
            assert 0 <= index && index < obj.getEmptyLength();
        }

        @Specialization(guards = "obj.isEmptyType()")
        protected static final void doEmptyArrayToBoolean(final ArrayObject obj, final long index, final boolean value) {
            obj.transitionFromEmptyToBooleans();
            doArrayOfBooleans(obj, index, value);
        }

        @Specialization(guards = {"obj.isEmptyType()", "!isLongNilTag(value)"})
        protected static final void doEmptyArrayToLong(final ArrayObject obj, final long index, final long value) {
            obj.transitionFromEmptyToLongs(index, value);
        }

        @Specialization(guards = {"obj.isEmptyType()", "!isDoubleNilTag(value)"})
        protected static final void doEmptyArrayToDouble(final ArrayObject obj, final long index, final double value) {
            obj.transitionFromEmptyToDoubles(index, value);
        }

        @Specialization(guards = {"obj.isEmptyType()", "isEmptyToObjectsValue(value)"})
        protected static final void doEmptyArrayToObject(final ArrayObject obj, final long index, final Object value) {
            obj.transitionFromEmptyToObjects();
            doArrayOfObjects(obj, index, value);
        }

        /* --- Boolean (byte[]) --- */

        @Specialization(guards = "obj.isBooleanType()")
        protected static final void doArrayOfBooleans(final ArrayObject obj, final long index, final boolean value) {
            obj.setByte(index, value ? ArrayObject.BOOLEAN_TRUE_TAG : ArrayObject.BOOLEAN_FALSE_TAG);
        }

        @Specialization(guards = "obj.isBooleanType()")
        protected static final void doArrayOfBooleansNil(final ArrayObject obj, final long index, @SuppressWarnings("unused") final NilObject value) {
            obj.setByte(index, ArrayObject.BOOLEAN_NIL_TAG);
        }

        @Specialization(guards = {"obj.isBooleanType()", "!isBooleanOrNil(value)"})
        protected static final void doArrayOfBooleansGeneric(final Node node, final ArrayObject obj, final long index, final Object value,
                        @Exclusive @Cached final InlinedBranchProfile isNilTagBranchProfile) {
            obj.transitionFromBooleansToObjects(isNilTagBranchProfile, node);
            doArrayOfObjects(obj, index, value);
        }

        /* --- PackedLong (long[]) --- */

        /* Reject LONG_NIL_TAG even when packed so demotion to PartiallyEmptyLong stays collision-free. */
        @Specialization(guards = {"obj.isLongType()", "!isLongNilTag(value)"})
        protected static final void doPackedLongs(final ArrayObject obj, final long index, final long value) {
            obj.setLong(index, value);
        }

        @Specialization(guards = "obj.isLongType()")
        protected static final void doPackedLongsNil(final ArrayObject obj, final long index, @SuppressWarnings("unused") final NilObject value) {
            obj.transitionFromPackedLongsToPartiallyEmpty(index);
        }

        @Specialization(guards = {"obj.isLongType()", "!isValidLongOrNil(value)"})
        protected static final void doPackedLongsGeneric(final ArrayObject obj, final long index, final Object value) {
            obj.transitionFromPackedLongsToObjects();
            doArrayOfObjects(obj, index, value);
        }

        /* --- PartiallyEmptyLong --- */

        @Specialization(guards = {"obj.isPartiallyEmptyLongType()", "!isLongNilTag(value)"})
        protected static final void doPartiallyEmptyLongs(final Node node, final ArrayObject obj, final long index, final long value,
                        @Shared("peLongContiguous") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("peLongToSparse") @Cached final InlinedBranchProfile toSparseProfile) {
            obj.getPartiallyEmptyLongStorage().write(obj, index, value, contiguousProfile, toSparseProfile, node);
        }

        @Specialization(guards = "obj.isPartiallyEmptyLongType()")
        protected static final void doPartiallyEmptyLongsNil(final Node node, final ArrayObject obj, final long index, @SuppressWarnings("unused") final NilObject value,
                        @Shared("peLongContiguous") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("peLongToSparse") @Cached final InlinedBranchProfile toSparseProfile) {
            obj.getPartiallyEmptyLongStorage().writeNil(index, contiguousProfile, toSparseProfile, node);
        }

        @Specialization(guards = {"obj.isPartiallyEmptyLongType()", "!isValidLongOrNil(value)"})
        protected static final void doPartiallyEmptyLongsGeneric(final Node node, final ArrayObject obj, final long index, final Object value,
                        @Shared("peLongContiguous") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("isNilTagProfile") @Cached final InlinedConditionProfile isNilTagProfile) {
            obj.transitionFromPartiallyEmptyLongsToObjects(contiguousProfile, isNilTagProfile, node);
            doArrayOfObjects(obj, index, value);
        }

        /* --- PackedDouble (double[]) --- */

        /* Reject DOUBLE_NIL_TAG even when packed so demotion to PartiallyEmptyDouble stays collision-free. */
        @Specialization(guards = {"obj.isDoubleType()", "!isDoubleNilTag(value)"})
        protected static final void doPackedDoubles(final ArrayObject obj, final long index, final double value) {
            obj.setDouble(index, value);
        }

        @Specialization(guards = "obj.isDoubleType()")
        protected static final void doPackedDoublesNil(final ArrayObject obj, final long index, @SuppressWarnings("unused") final NilObject value) {
            obj.transitionFromPackedDoublesToPartiallyEmpty(index);
        }

        @Specialization(guards = {"obj.isDoubleType()", "!isValidDoubleOrNil(value)"})
        protected static final void doPackedDoublesGeneric(final ArrayObject obj, final long index, final Object value) {
            obj.transitionFromPackedDoublesToObjects();
            doArrayOfObjects(obj, index, value);
        }

        /* --- PartiallyEmptyDouble --- */

        @Specialization(guards = {"obj.isPartiallyEmptyDoubleType()", "!isDoubleNilTag(value)"})
        protected static final void doPartiallyEmptyDoubles(final Node node, final ArrayObject obj, final long index, final double value,
                        @Shared("peDoubleContiguous") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("peDoubleToSparse") @Cached final InlinedBranchProfile toSparseProfile) {
            obj.getPartiallyEmptyDoubleStorage().write(obj, index, value, contiguousProfile, toSparseProfile, node);
        }

        @Specialization(guards = "obj.isPartiallyEmptyDoubleType()")
        protected static final void doPartiallyEmptyDoublesNil(final Node node, final ArrayObject obj, final long index, @SuppressWarnings("unused") final NilObject value,
                        @Shared("peDoubleContiguous") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("peDoubleToSparse") @Cached final InlinedBranchProfile toSparseProfile) {
            obj.getPartiallyEmptyDoubleStorage().writeNil(index, contiguousProfile, toSparseProfile, node);
        }

        @Specialization(guards = {"obj.isPartiallyEmptyDoubleType()", "!isValidDoubleOrNil(value)"})
        protected static final void doPartiallyEmptyDoublesGeneric(final Node node, final ArrayObject obj, final long index, final Object value,
                        @Shared("peDoubleContiguous") @Cached final InlinedConditionProfile contiguousProfile,
                        @Shared("isNilTagProfile") @Cached final InlinedConditionProfile isNilTagProfile) {
            obj.transitionFromPartiallyEmptyDoublesToObjects(contiguousProfile, isNilTagProfile, node);
            doArrayOfObjects(obj, index, value);
        }
    }
}
