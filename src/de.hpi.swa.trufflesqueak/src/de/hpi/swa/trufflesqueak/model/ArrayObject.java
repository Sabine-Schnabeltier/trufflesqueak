/*
 * Copyright (c) 2017-2027 Software Architecture Group, Hasso Plattner Institute
 * Copyright (c) 2021-2027 Oracle and/or its affiliates
 *
 * Licensed under the MIT License.
 */
package de.hpi.swa.trufflesqueak.model;

import java.util.Arrays;

import org.graalvm.collections.UnmodifiableEconomicMap;

import com.oracle.truffle.api.CompilerAsserts;
import com.oracle.truffle.api.CompilerDirectives.TruffleBoundary;
import com.oracle.truffle.api.nodes.Node;
import com.oracle.truffle.api.profiles.InlinedBranchProfile;
import com.oracle.truffle.api.profiles.InlinedConditionProfile;

import de.hpi.swa.trufflesqueak.image.SqueakImageChunk;
import de.hpi.swa.trufflesqueak.image.SqueakImageConstants;
import de.hpi.swa.trufflesqueak.image.SqueakImageWriter;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodes.ArrayObjectSizeNode;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodes.ArrayObjectWriteNode;
import de.hpi.swa.trufflesqueak.util.ArrayUtils;
import de.hpi.swa.trufflesqueak.util.LogUtils;
import de.hpi.swa.trufflesqueak.util.ObjectGraphUtils.ObjectTracer;
import de.hpi.swa.trufflesqueak.util.UnsafeUtils;

public final class ArrayObject extends AbstractSqueakObjectWithClassAndHash {
    public static final byte BOOLEAN_NIL_TAG = 0;
    public static final byte BOOLEAN_TRUE_TAG = 1;
    public static final byte BOOLEAN_FALSE_TAG = -1;
    public static final long LONG_NIL_TAG = Long.MIN_VALUE + 42; // Rather unlikely long.
    public static final double DOUBLE_NIL_TAG = Double.longBitsToDouble(0x7ff8000000000001L); // NaN+1.
    public static final long DOUBLE_NIL_TAG_LONG = Double.doubleToRawLongBits(DOUBLE_NIL_TAG);

    private Object storage;

    public ArrayObject() {
        super(); // for special ArrayObjects only
    }

    public ArrayObject(final SqueakImageChunk chunk) {
        super(chunk);
    }

    private ArrayObject(final ClassObject classObject, final Object storage) {
        super(classObject);
        this.storage = storage;
    }

    public ArrayObject(final ArrayObject original, final Object storageCopy) {
        super(original);
        storage = storageCopy;
    }

    public static ArrayObject createEmptyStrategy(final ClassObject classObject, final int size) {
        return new ArrayObject(classObject, size);
    }

    public static ArrayObject createWithStorage(final ClassObject classObject, final Object storage) {
        return new ArrayObject(classObject, storage);
    }

    public static boolean isDoubleNilTag(final double value) {
        return Double.doubleToRawLongBits(value) == DOUBLE_NIL_TAG_LONG;
    }

    public static boolean isLongNilTag(final long value) {
        return value == LONG_NIL_TAG;
    }

    public static boolean isBooleanOrNil(final Object value) {
        return value instanceof Boolean || value == NilObject.SINGLETON;
    }

    public static boolean isValidLongOrNil(final Object value) {
        return value == NilObject.SINGLETON || (value instanceof Long l && !isLongNilTag(l));
    }

    public static boolean isValidDoubleOrNil(final Object value) {
        return value == NilObject.SINGLETON || (value instanceof Double d && !isDoubleNilTag(d));
    }

    public static boolean isEmptyToObjectsValue(final Object value) {
        if (value == NilObject.SINGLETON || value instanceof Boolean) {
            return false;
        }
        if (value instanceof Long l) {
            return isLongNilTag(l);
        }
        if (value instanceof Double d) {
            return isDoubleNilTag(d);
        }
        return true;
    }

    @Override
    public void fillin(final SqueakImageChunk chunk) {
        final int valuesLength = chunk.getWordSize();
        storage = valuesLength;
        for (int i = 0; i < valuesLength; i++) {
            ArrayObjectWriteNode.executeUncached(this, i, chunk.getPointer(i));
        }
    }

    public void become(final ArrayObject other) {
        becomeOtherClass(other);
        final Object otherStorage = other.storage;
        other.setStorage(storage);
        setStorage(otherStorage);
    }

    public byte getByte(final long index) {
        assert isBooleanType();
        return UnsafeUtils.getByte((byte[]) storage, (int) index);
    }

    public void setByte(final long index, final byte value) {
        assert isBooleanType();
        UnsafeUtils.putByte((byte[]) storage, (int) index, value);
    }

    public int getBooleanLength() {
        return getBooleanStorage().length;
    }

    public byte[] getBooleanStorage() {
        assert isBooleanType();
        return (byte[]) storage;
    }

    public double getDouble(final long index) {
        assert isDoubleType();
        return UnsafeUtils.getDouble((double[]) storage, index);
    }

    public void setDouble(final long index, final double value) {
        assert isDoubleType() && !isDoubleNilTag(value);
        UnsafeUtils.putDouble((double[]) storage, index, value);
    }

    public int getDoubleLength() {
        return getDoubleStorage().length;
    }

    public double[] getDoubleStorage() {
        assert isDoubleType();
        return (double[]) storage;
    }

    public PartiallyEmptyDouble getPartiallyEmptyDoubleStorage() {
        assert isPartiallyEmptyDoubleType();
        return (PartiallyEmptyDouble) storage;
    }

    public int getPartiallyEmptyDoubleLength() {
        return getPartiallyEmptyDoubleStorage().getLength();
    }

    public int getEmptyLength() {
        return getEmptyStorage();
    }

    public int getEmptyStorage() {
        assert isEmptyType();
        return (int) storage;
    }

    public long getLong(final long index) {
        assert isLongType();
        return UnsafeUtils.getLong((long[]) storage, index);
    }

    public void setLong(final long index, final long value) {
        assert isLongType() && !isLongNilTag(value);
        UnsafeUtils.putLong((long[]) storage, index, value);
    }

    public int getLongLength() {
        return getLongStorage().length;
    }

    public long[] getLongStorage() {
        assert isLongType();
        return (long[]) storage;
    }

    public PartiallyEmptyLong getPartiallyEmptyLongStorage() {
        assert isPartiallyEmptyLongType();
        return (PartiallyEmptyLong) storage;
    }

    public int getPartiallyEmptyLongLength() {
        return getPartiallyEmptyLongStorage().getLength();
    }

    public Object getObject(final long index) {
        assert isObjectType();
        return UnsafeUtils.getObject((Object[]) storage, index);
    }

    public void setObject(final long index, final Object value) {
        assert isObjectType();
        UnsafeUtils.putObject((Object[]) storage, index, value);
    }

    public int getObjectLength() {
        return getObjectStorage().length;
    }

    public Object[] getObjectStorage() {
        assert isObjectType();
        return (Object[]) storage;
    }

    @Override
    public int instsize() {
        return 0;
    }

    @Override
    public int size() {
        CompilerAsserts.neverPartOfCompilation();
        return ArrayObjectSizeNode.executeUncached(this);
    }

    public boolean isCharType() {
        /* Compatibility shim for TruffleSqueakUtilities class>>#arrayStatistics. */
        return false;
    }

    public boolean isBooleanType() {
        return storage instanceof byte[];
    }

    /** True when backed by a packed (nil-free) double[]. */
    public boolean isDoubleType() {
        return storage instanceof double[];
    }

    public boolean isPartiallyEmptyDoubleType() {
        return storage instanceof PartiallyEmptyDouble;
    }

    public boolean isEmptyType() {
        return storage instanceof Integer;
    }

    /** True when backed by a packed (nil-free) long[]. */
    public boolean isLongType() {
        return storage instanceof long[];
    }

    public boolean isPartiallyEmptyLongType() {
        return storage instanceof PartiallyEmptyLong;
    }

    public boolean isObjectType() {
        return storage instanceof Object[];
    }

    public boolean hasSameStorageType(final ArrayObject other) {
        return storage.getClass() == other.storage.getClass();
    }

    public void setStorage(final Object newStorage) {
        storage = newStorage;
    }

    public static Object toObjectFromBoolean(final byte value, final InlinedBranchProfile isNilTagProfile, final Node node) {
        if (value == BOOLEAN_FALSE_TAG) {
            return BooleanObject.FALSE;
        } else if (value == BOOLEAN_TRUE_TAG) {
            return BooleanObject.TRUE;
        } else {
            isNilTagProfile.enter(node);
            assert value == BOOLEAN_NIL_TAG;
            return NilObject.SINGLETON;
        }
    }

    public static Object toObjectFromLong(final long value, final InlinedConditionProfile isNilTagProfile, final Node node) {
        return isNilTagProfile.profile(node, isLongNilTag(value)) ? NilObject.SINGLETON : value;
    }

    public static Object toObjectFromDouble(final double value, final InlinedConditionProfile isNilTagProfile, final Node node) {
        return isNilTagProfile.profile(node, isDoubleNilTag(value)) ? NilObject.SINGLETON : value;
    }

    public void transitionFromBooleansToObjects(final InlinedBranchProfile isNilTagProfile, final Node node) {
        LogUtils.ARRAY_STATEGIES.finer("transition from Booleans to Objects");
        final byte[] booleans = getBooleanStorage();
        final Object[] objects = new Object[booleans.length];
        for (int i = 0; i < booleans.length; i++) {
            objects[i] = toObjectFromBoolean(booleans[i], isNilTagProfile, node);
        }
        storage = objects;
    }

    public void transitionFromEmptyToBooleans() {
        // Zero-initialized, no need to fill with BOOLEAN_NIL_TAG.
        storage = new byte[getEmptyStorage()];
    }

    public void transitionFromEmptyToDoubles(final long index, final double value) {
        assert !isDoubleNilTag(value);
        final int length = getEmptyLength();
        if (length == 1) {
            assert index == 0;
            storage = new double[]{value};
        } else {
            storage = new PartiallyEmptyDouble(length, (int) index, value);
        }
    }

    public void transitionFromEmptyToLongs(final long index, final long value) {
        assert !isLongNilTag(value);
        final int length = getEmptyLength();
        if (length == 1) {
            assert index == 0;
            storage = new long[]{value};
        } else {
            storage = new PartiallyEmptyLong(length, (int) index, value);
        }
    }

    public void transitionFromEmptyToObjects() {
        storage = ArrayUtils.withAll(getEmptyLength(), NilObject.SINGLETON);
    }

    public void transitionFromPackedLongsToPartiallyEmpty(final long index) {
        storage = PartiallyEmptyLong.fromPackedWithNilAt(getLongStorage(), (int) index);
    }

    public void transitionFromPackedLongsToObjects() {
        LogUtils.ARRAY_STATEGIES.finer("transition from PackedLongs to Objects");
        final long[] longs = getLongStorage();
        final Object[] objects = new Object[longs.length];
        for (int i = 0; i < longs.length; i++) {
            objects[i] = longs[i];
        }
        storage = objects;
    }

    public void transitionFromPartiallyEmptyLongsToObjects(final InlinedConditionProfile contiguousProfile,
                    final InlinedConditionProfile isNilTagProfile, final Node node) {
        LogUtils.ARRAY_STATEGIES.finer("transition from PartiallyEmptyLongs to Objects");
        storage = getPartiallyEmptyLongStorage().toObjectArray(contiguousProfile, isNilTagProfile, node);
    }

    public void transitionFromPackedDoublesToPartiallyEmpty(final long index) {
        storage = PartiallyEmptyDouble.fromPackedWithNilAt(getDoubleStorage(), (int) index);
    }

    public void transitionFromPackedDoublesToObjects() {
        LogUtils.ARRAY_STATEGIES.finer("transition from PackedDoubles to Objects");
        final double[] doubles = getDoubleStorage();
        final Object[] objects = new Object[doubles.length];
        for (int i = 0; i < doubles.length; i++) {
            objects[i] = doubles[i];
        }
        storage = objects;
    }

    public void transitionFromPartiallyEmptyDoublesToObjects(final InlinedConditionProfile contiguousProfile,
                    final InlinedConditionProfile isNilTagProfile, final Node node) {
        LogUtils.ARRAY_STATEGIES.finer("transition from PartiallyEmptyDoubles to Objects");
        storage = getPartiallyEmptyDoubleStorage().toObjectArray(contiguousProfile, isNilTagProfile, node);
    }

    @Override
    public void pointersBecomeOneWay(final UnmodifiableEconomicMap<Object, Object> fromToMap) {
        super.pointersBecomeOneWay(fromToMap);
        if (isObjectType()) {
            ArrayUtils.replaceAll(getObjectStorage(), fromToMap);
        }
    }

    @Override
    public void tracePointers(final ObjectTracer tracer) {
        super.tracePointers(tracer);
        if (isObjectType()) {
            tracer.addAllIfUnmarked(getObjectStorage());
        }
    }

    @Override
    public void trace(final SqueakImageWriter writer) {
        super.trace(writer);
        if (isObjectType()) {
            writer.traceAllIfNecessary(getObjectStorage());
        }
    }

    @Override
    public void write(final SqueakImageWriter writer) {
        if (!writeHeader(writer)) {
            return;
        }
        if (isEmptyType()) {
            for (int i = 0; i < getEmptyLength(); i++) {
                writer.writeNil();
            }
        } else if (isBooleanType()) {
            for (final byte item : getBooleanStorage()) {
                if (item == BOOLEAN_FALSE_TAG) {
                    writer.writeFalse();
                } else if (item == BOOLEAN_TRUE_TAG) {
                    writer.writeTrue();
                } else {
                    assert item == BOOLEAN_NIL_TAG;
                    writer.writeNil();
                }
            }
        } else if (isDoubleType()) {
            for (final double item : getDoubleStorage()) {
                writer.writeSmallFloat(item);
            }
        } else if (isPartiallyEmptyDoubleType()) {
            getPartiallyEmptyDoubleStorage().write(writer);
        } else if (isLongType()) {
            for (final long item : getLongStorage()) {
                writer.writeSmallInteger(item);
            }
        } else if (isPartiallyEmptyLongType()) {
            getPartiallyEmptyLongStorage().write(writer);
        } else if (isObjectType()) {
            writer.writeObjects(getObjectStorage());
        }
    }

    public void writeAsHiddenRoots(final SqueakImageWriter writer) {
        assert isObjectType();
        /* Write header. */
        final long numSlots = getObjectLength();
        assert numSlots >= SqueakImageConstants.OVERFLOW_SLOTS;
        writer.writeLong(numSlots | SqueakImageConstants.SLOTS_MASK);
        writer.writeObjectHeader(SqueakImageConstants.OVERFLOW_SLOTS, 0, getSqueakClass().getInstanceSpecification(), 0, SqueakImageConstants.ARRAY_CLASS_INDEX_PUN);
        /* Write content. */
        for (final Object item : getObjectStorage()) {
            writer.writeObject(item);
        }
    }

    public static final class PartiallyEmptyLong {
        private final long[] data;
        /** Non-negative: contiguous active slice [lwm, lwm + count). -1: sparse LONG_NIL_TAG mode. */
        private int lwm;
        private int count;

        public PartiallyEmptyLong(final int length, final int firstIndex, final long firstValue) {
            assert length > 1 && !isLongNilTag(firstValue);
            this.data = new long[length];
            UnsafeUtils.putLong(this.data, firstIndex, firstValue);
            this.lwm = firstIndex;
            this.count = 1;
        }

        private PartiallyEmptyLong(final long[] data, final int lwm, final int count) {
            this.data = data;
            this.lwm = lwm;
            this.count = count;
        }

        public static PartiallyEmptyLong fromContiguousSlice(final long[] storage, final int lwm, final int count) {
            assert 0 < count && count < storage.length && 0 <= lwm && lwm + count <= storage.length;
            return new PartiallyEmptyLong(storage, lwm, count);
        }

        public static PartiallyEmptyLong fromPackedWithNilAt(final long[] packedData, final int nilIndex) {
            final int len = packedData.length;
            if (len == 1) {
                return new PartiallyEmptyLong(packedData, 0, 0);
            } else if (nilIndex == 0) {
                return new PartiallyEmptyLong(packedData, 1, len - 1);
            } else if (nilIndex == len - 1) {
                return new PartiallyEmptyLong(packedData, 0, len - 1);
            } else {
                UnsafeUtils.putLong(packedData, nilIndex, LONG_NIL_TAG);
                return new PartiallyEmptyLong(packedData, -1, len - 1);
            }
        }

        public PartiallyEmptyLong copy() {
            return new PartiallyEmptyLong(data.clone(), lwm, count);
        }

        public int getLength() {
            return data.length;
        }

        public boolean containsNil() {
            return count < data.length;
        }

        public boolean contains(final long thang) {
            if (isLongNilTag(thang)) {
                return false;
            }
            final long[] d = this.data;
            if (lwm >= 0) {
                final int end = lwm + count;
                for (int i = lwm; i < end; i++) {
                    if (d[i] == thang) {
                        return true;
                    }
                }
                return false;
            } else {
                return ArrayUtils.contains(d, thang);
            }
        }

        public Object read(final long index, final InlinedConditionProfile contiguousProfile,
                        final InlinedConditionProfile hitOrNilProfile, final Node node) {
            if (contiguousProfile.profile(node, lwm >= 0)) {
                return hitOrNilProfile.profile(node, Integer.compareUnsigned((int) index - lwm, count) < 0) ? UnsafeUtils.getLong(data, index) : NilObject.SINGLETON;
            } else {
                final long value = UnsafeUtils.getLong(data, index);
                return hitOrNilProfile.profile(node, isLongNilTag(value)) ? NilObject.SINGLETON : value;
            }
        }

        public void write(final ArrayObject owner, final long index, final long value,
                        final InlinedConditionProfile contiguousProfile,
                        final InlinedBranchProfile toSparseProfile, final Node node) {
            assert !isLongNilTag(value);
            final int idx = (int) index;
            final long[] d = this.data;
            if (contiguousProfile.profile(node, lwm >= 0)) {
                if (count == 0) {
                    UnsafeUtils.putLong(d, index, value);
                    if (d.length == 1) {
                        owner.setStorage(d);
                    } else {
                        lwm = idx;
                        count = 1;
                    }
                } else {
                    final int offset = idx - lwm;
                    if (Integer.compareUnsigned(offset, count) < 0) {
                        UnsafeUtils.putLong(d, index, value);
                    } else if (offset == count) {
                        UnsafeUtils.putLong(d, index, value);
                        final int newCount = count + 1;
                        if (newCount == d.length) {
                            owner.setStorage(d);
                        } else {
                            count = newCount;
                        }
                    } else if (offset == -1) {
                        UnsafeUtils.putLong(d, index, value);
                        lwm = idx;
                        final int newCount = count + 1;
                        if (newCount == d.length) {
                            owner.setStorage(d);
                        } else {
                            count = newCount;
                        }
                    } else {
                        toSparseProfile.enter(node);
                        writeTransitionToSparse(owner, d, index, value);
                    }
                }
            } else {
                writeSparse(owner, d, index, value);
            }
        }

        public void writeNil(final long index, final InlinedConditionProfile contiguousProfile,
                        final InlinedBranchProfile toSparseProfile, final Node node) {
            final int idx = (int) index;
            final long[] d = this.data;
            if (contiguousProfile.profile(node, lwm >= 0)) {
                final int offset = idx - lwm;
                if (Integer.compareUnsigned(offset, count) >= 0) {
                    return;
                }
                if (offset == count - 1) {
                    count--;
                } else if (offset == 0) {
                    lwm++;
                    count--;
                } else {
                    toSparseProfile.enter(node);
                    writeNilTransitionToSparse(d, index);
                }
            } else {
                if (!isLongNilTag(UnsafeUtils.getLong(d, index))) {
                    UnsafeUtils.putLong(d, index, LONG_NIL_TAG);
                    if (--count == 0) {
                        lwm = 0;
                    }
                }
            }
        }

        @TruffleBoundary
        private void writeTransitionToSparse(final ArrayObject owner, final long[] d, final long index, final long value) {
            toSparse(d);
            writeSparse(owner, d, index, value);
        }

        private void writeSparse(final ArrayObject owner, final long[] d, final long index, final long value) {
            final long old = UnsafeUtils.getLong(d, index);
            UnsafeUtils.putLong(d, index, value);
            if (isLongNilTag(old)) {
                final int newCount = count + 1;
                if (newCount == d.length) {
                    owner.setStorage(d);
                } else {
                    count = newCount;
                }
            }
        }

        @TruffleBoundary
        private void writeNilTransitionToSparse(final long[] d, final long index) {
            toSparse(d);
            UnsafeUtils.putLong(d, index, LONG_NIL_TAG);
            count--;
        }

        @TruffleBoundary
        private void toSparse(final long[] d) {
            assert lwm >= 0;
            if (lwm > 0) {
                Arrays.fill(d, 0, lwm, LONG_NIL_TAG);
            }
            final int hwm = lwm + count;
            if (hwm < d.length) {
                Arrays.fill(d, hwm, d.length, LONG_NIL_TAG);
            }
            lwm = -1;
        }

        private int countNonNilsInRange(final int sliceStart, final int sliceCount) {
            if (lwm >= 0) {
                final int overlapStart = Math.max(sliceStart, lwm);
                final int overlapEnd = Math.min(sliceStart + sliceCount, lwm + count);
                return Math.max(0, overlapEnd - overlapStart);
            } else {
                int nonNils = 0;
                final int end = sliceStart + sliceCount;
                for (int i = sliceStart; i < end; i++) {
                    if (!isLongNilTag(data[i])) {
                        nonNils++;
                    }
                }
                return nonNils;
            }
        }

        public void copyIntoEmpty(final ArrayObject rcvr, final int rcvrLength, final int start0, final int copyCount, final int replStart0) {
            if (copyCount <= 0) {
                return;
            }
            final int copiedNonNils = countNonNilsInRange(replStart0, copyCount);
            if (copiedNonNils == 0) {
                return;
            }
            if (copiedNonNils == copyCount) {
                if (copyCount == rcvrLength) {
                    rcvr.setStorage(Arrays.copyOfRange(data, replStart0, replStart0 + copyCount));
                } else {
                    final long[] newStorage = new long[rcvrLength];
                    System.arraycopy(data, replStart0, newStorage, start0, copyCount);
                    rcvr.setStorage(new PartiallyEmptyLong(newStorage, start0, copyCount));
                }
                return;
            }
            if (lwm >= 0) {
                final int overlapStart = Math.max(replStart0, lwm);
                final int destOverlapStart = start0 + (overlapStart - replStart0);
                final long[] newStorage = new long[rcvrLength];
                System.arraycopy(data, overlapStart, newStorage, destOverlapStart, copiedNonNils);
                rcvr.setStorage(new PartiallyEmptyLong(newStorage, destOverlapStart, copiedNonNils));
            } else {
                copyIntoEmptySparse(rcvr, rcvrLength, start0, copyCount, replStart0, copiedNonNils);
            }
        }

        @TruffleBoundary
        private void copyIntoEmptySparse(final ArrayObject rcvr, final int rcvrLength, final int start0, final int copyCount,
                        final int replStart0, final int copiedNonNils) {
            final long[] newStorage = new long[rcvrLength];
            if (start0 > 0) {
                Arrays.fill(newStorage, 0, start0, LONG_NIL_TAG);
            }
            System.arraycopy(data, replStart0, newStorage, start0, copyCount);
            final int stop0 = start0 + copyCount;
            if (stop0 < rcvrLength) {
                Arrays.fill(newStorage, stop0, rcvrLength, LONG_NIL_TAG);
            }
            rcvr.setStorage(new PartiallyEmptyLong(newStorage, -1, copiedNonNils));
        }

        public void replaceFrom(final ArrayObject rcvrOwner, final int start0, final int copyCount, final PartiallyEmptyLong source, final int replStart0) {
            if (copyCount <= 0 || (this == source && start0 == replStart0)) {
                return;
            }
            final int copiedNonNils = source.countNonNilsInRange(replStart0, copyCount);
            if (lwm >= 0) {
                if (copiedNonNils == 0 && (count == 0 || start0 >= lwm + count || start0 + copyCount <= lwm)) {
                    return;
                }
                if (copiedNonNils == copyCount) {
                    if (count == 0) {
                        System.arraycopy(source.data, replStart0, data, start0, copyCount);
                        if (copyCount == data.length) {
                            rcvrOwner.setStorage(data);
                        } else {
                            lwm = start0;
                            count = copyCount;
                        }
                        return;
                    } else if (start0 <= lwm + count && lwm <= start0 + copyCount) {
                        final int newLwm = Math.min(lwm, start0);
                        final int newCount = Math.max(lwm + count, start0 + copyCount) - newLwm;
                        System.arraycopy(source.data, replStart0, data, start0, copyCount);
                        if (newCount == data.length) {
                            rcvrOwner.setStorage(data);
                        } else {
                            lwm = newLwm;
                            count = newCount;
                        }
                        return;
                    }
                }
            }
            replaceFromSparse(rcvrOwner, start0, copyCount, source, replStart0, copiedNonNils);
        }

        @TruffleBoundary
        private void replaceFromSparse(final ArrayObject rcvrOwner, final int start0, final int copyCount,
                        final PartiallyEmptyLong source, final int replStart0, final int copiedNonNils) {
            final int oldDestNonNils = countNonNilsInRange(start0, copyCount);
            if (lwm >= 0) {
                toSparse(data);
            }
            if (source.lwm < 0) {
                System.arraycopy(source.data, replStart0, data, start0, copyCount);
            } else if (copiedNonNils == 0) {
                Arrays.fill(data, start0, start0 + copyCount, LONG_NIL_TAG);
            } else {
                final int srcEnd = replStart0 + copyCount;
                final int overlapStart = Math.max(replStart0, source.lwm);
                final int overlapEnd = Math.min(srcEnd, source.lwm + source.count);
                final int leadNils = overlapStart - replStart0;
                if (leadNils > 0) {
                    Arrays.fill(data, start0, start0 + leadNils, LONG_NIL_TAG);
                }
                System.arraycopy(source.data, overlapStart, data, start0 + leadNils, overlapEnd - overlapStart);
                final int copiedSoFar = leadNils + (overlapEnd - overlapStart);
                if (copiedSoFar < copyCount) {
                    Arrays.fill(data, start0 + copiedSoFar, start0 + copyCount, LONG_NIL_TAG);
                }
            }
            final int newCount = count - oldDestNonNils + copiedNonNils;
            if (newCount == data.length) {
                rcvrOwner.setStorage(data);
            } else {
                count = newCount;
                if (newCount == 0) {
                    lwm = 0;
                }
            }
        }

        public void replaceFromPacked(final ArrayObject rcvrOwner, final int start0, final int copyCount, final long[] source, final int replStart0) {
            if (copyCount <= 0) {
                return;
            }
            if (copyCount == data.length) {
                System.arraycopy(source, replStart0, data, 0, copyCount);
                rcvrOwner.setStorage(data);
                return;
            }
            if (lwm >= 0) {
                if (count == 0) {
                    System.arraycopy(source, replStart0, data, start0, copyCount);
                    lwm = start0;
                    count = copyCount;
                    return;
                } else if (start0 <= lwm + count && lwm <= start0 + copyCount) {
                    final int newLwm = Math.min(lwm, start0);
                    final int newCount = Math.max(lwm + count, start0 + copyCount) - newLwm;
                    System.arraycopy(source, replStart0, data, start0, copyCount);
                    if (newCount == data.length) {
                        rcvrOwner.setStorage(data);
                    } else {
                        lwm = newLwm;
                        count = newCount;
                    }
                    return;
                }
                toSparse(data);
                System.arraycopy(source, replStart0, data, start0, copyCount);
                count += copyCount;
                return;
            }
            final int oldDestNonNils = countNonNilsInRange(start0, copyCount);
            System.arraycopy(source, replStart0, data, start0, copyCount);
            final int newCount = count - oldDestNonNils + copyCount;
            if (newCount == data.length) {
                rcvrOwner.setStorage(data);
            } else {
                count = newCount;
            }
        }

        public void copyIntoPacked(final ArrayObject rcvrOwner, final long[] dest, final int start0, final int copyCount, final int replStart0) {
            if (copyCount <= 0) {
                return;
            }
            final int copiedNonNils = countNonNilsInRange(replStart0, copyCount);
            if (copiedNonNils == copyCount) {
                System.arraycopy(data, replStart0, dest, start0, copyCount);
                return;
            }
            final int newDestCount = dest.length - copyCount + copiedNonNils;
            if (newDestCount == 0) {
                rcvrOwner.setStorage(new PartiallyEmptyLong(dest, 0, 0));
                return;
            }
            if (copiedNonNils == 0) {
                if (start0 == 0) {
                    rcvrOwner.setStorage(new PartiallyEmptyLong(dest, copyCount, newDestCount));
                    return;
                } else if (start0 + copyCount == dest.length) {
                    rcvrOwner.setStorage(new PartiallyEmptyLong(dest, 0, start0));
                    return;
                }
            } else if (lwm >= 0 && copyCount == dest.length) {
                final int overlapStart = Math.max(replStart0, lwm);
                final int destOverlapStart = overlapStart - replStart0;
                System.arraycopy(data, overlapStart, dest, destOverlapStart, copiedNonNils);
                rcvrOwner.setStorage(new PartiallyEmptyLong(dest, destOverlapStart, copiedNonNils));
                return;
            }
            copyIntoPackedSparse(rcvrOwner, dest, start0, copyCount, replStart0, copiedNonNils, newDestCount);
        }

        @TruffleBoundary
        private void copyIntoPackedSparse(final ArrayObject rcvrOwner, final long[] dest, final int start0, final int copyCount,
                        final int replStart0, final int copiedNonNils, final int newDestCount) {
            if (lwm < 0) {
                System.arraycopy(data, replStart0, dest, start0, copyCount);
            } else if (copiedNonNils == 0) {
                Arrays.fill(dest, start0, start0 + copyCount, LONG_NIL_TAG);
            } else {
                final int srcEnd = replStart0 + copyCount;
                final int overlapStart = Math.max(replStart0, lwm);
                final int overlapEnd = Math.min(srcEnd, lwm + count);
                final int leadNils = overlapStart - replStart0;
                if (leadNils > 0) {
                    Arrays.fill(dest, start0, start0 + leadNils, LONG_NIL_TAG);
                }
                System.arraycopy(data, overlapStart, dest, start0 + leadNils, overlapEnd - overlapStart);
                final int copiedSoFar = leadNils + (overlapEnd - overlapStart);
                if (copiedSoFar < copyCount) {
                    Arrays.fill(dest, start0 + copiedSoFar, start0 + copyCount, LONG_NIL_TAG);
                }
            }
            rcvrOwner.setStorage(new PartiallyEmptyLong(dest, -1, newDestCount));
        }

        public void copyIntoObjectArray(final Object[] target, final int targetOffset,
                        final InlinedConditionProfile contiguousProfile,
                        final InlinedConditionProfile isNilTagProfile, final Node node) {
            final long[] d = this.data;
            final int len = d.length;
            if (contiguousProfile.profile(node, lwm >= 0)) {
                final int start = lwm;
                final int end = start + count;
                if (start > 0) {
                    ArrayUtils.fill(target, targetOffset, targetOffset + start, NilObject.SINGLETON);
                }
                for (int i = start; i < end; i++) {
                    target[targetOffset + i] = d[i];
                }
                if (end < len) {
                    ArrayUtils.fill(target, targetOffset + end, targetOffset + len, NilObject.SINGLETON);
                }
            } else {
                for (int i = 0; i < len; i++) {
                    target[targetOffset + i] = toObjectFromLong(d[i], isNilTagProfile, node);
                }
            }
        }

        public Object[] toObjectArray(final InlinedConditionProfile contiguousProfile,
                        final InlinedConditionProfile isNilTagProfile, final Node node) {
            final Object[] objects = new Object[data.length];
            copyIntoObjectArray(objects, 0, contiguousProfile, isNilTagProfile, node);
            return objects;
        }

        public void write(final SqueakImageWriter writer) {
            final long[] d = this.data;
            final int len = d.length;
            if (lwm >= 0) {
                final int start = lwm;
                final int end = start + count;
                for (int i = 0; i < start; i++) {
                    writer.writeNil();
                }
                for (int i = start; i < end; i++) {
                    writer.writeSmallInteger(d[i]);
                }
                for (int i = end; i < len; i++) {
                    writer.writeNil();
                }
            } else {
                for (final long item : d) {
                    if (isLongNilTag(item)) {
                        writer.writeNil();
                    } else {
                        writer.writeSmallInteger(item);
                    }
                }
            }
        }
    }

    public static final class PartiallyEmptyDouble {
        private final double[] data;
        /** Non-negative: contiguous active slice [lwm, lwm + count). -1: sparse DOUBLE_NIL_TAG mode. */
        private int lwm;
        private int count;

        public PartiallyEmptyDouble(final int length, final int firstIndex, final double firstValue) {
            assert length > 1 && !isDoubleNilTag(firstValue);
            this.data = new double[length];
            UnsafeUtils.putDouble(this.data, firstIndex, firstValue);
            this.lwm = firstIndex;
            this.count = 1;
        }

        private PartiallyEmptyDouble(final double[] data, final int lwm, final int count) {
            this.data = data;
            this.lwm = lwm;
            this.count = count;
        }

        public static PartiallyEmptyDouble fromContiguousSlice(final double[] storage, final int lwm, final int count) {
            assert 0 < count && count < storage.length && 0 <= lwm && lwm + count <= storage.length;
            return new PartiallyEmptyDouble(storage, lwm, count);
        }

        public static PartiallyEmptyDouble fromPackedWithNilAt(final double[] packedData, final int nilIndex) {
            final int len = packedData.length;
            if (len == 1) {
                return new PartiallyEmptyDouble(packedData, 0, 0);
            } else if (nilIndex == 0) {
                return new PartiallyEmptyDouble(packedData, 1, len - 1);
            } else if (nilIndex == len - 1) {
                return new PartiallyEmptyDouble(packedData, 0, len - 1);
            } else {
                UnsafeUtils.putDouble(packedData, nilIndex, DOUBLE_NIL_TAG);
                return new PartiallyEmptyDouble(packedData, -1, len - 1);
            }
        }

        public PartiallyEmptyDouble copy() {
            return new PartiallyEmptyDouble(data.clone(), lwm, count);
        }

        public int getLength() {
            return data.length;
        }

        public boolean containsNil() {
            return count < data.length;
        }

        public boolean contains(final double thang) {
            if (isDoubleNilTag(thang)) {
                return false;
            }
            final double[] d = this.data;
            if (lwm >= 0) {
                final long thangBits = Double.doubleToRawLongBits(thang);
                final int end = lwm + count;
                for (int i = lwm; i < end; i++) {
                    if (Double.doubleToRawLongBits(d[i]) == thangBits) {
                        return true;
                    }
                }
                return false;
            } else {
                return ArrayUtils.contains(d, thang);
            }
        }

        public Object read(final long index, final InlinedConditionProfile contiguousProfile,
                        final InlinedConditionProfile hitOrNilProfile, final Node node) {
            if (contiguousProfile.profile(node, lwm >= 0)) {
                return hitOrNilProfile.profile(node, Integer.compareUnsigned((int) index - lwm, count) < 0) ? UnsafeUtils.getDouble(data, index) : NilObject.SINGLETON;
            } else {
                final double value = UnsafeUtils.getDouble(data, index);
                return hitOrNilProfile.profile(node, isDoubleNilTag(value)) ? NilObject.SINGLETON : value;
            }
        }

        public void write(final ArrayObject owner, final long index, final double value,
                        final InlinedConditionProfile contiguousProfile,
                        final InlinedBranchProfile toSparseProfile, final Node node) {
            assert !isDoubleNilTag(value);
            final int idx = (int) index;
            final double[] d = this.data;
            if (contiguousProfile.profile(node, lwm >= 0)) {
                if (count == 0) {
                    UnsafeUtils.putDouble(d, index, value);
                    if (d.length == 1) {
                        owner.setStorage(d);
                    } else {
                        lwm = idx;
                        count = 1;
                    }
                } else {
                    final int offset = idx - lwm;
                    if (Integer.compareUnsigned(offset, count) < 0) {
                        UnsafeUtils.putDouble(d, index, value);
                    } else if (offset == count) {
                        UnsafeUtils.putDouble(d, index, value);
                        final int newCount = count + 1;
                        if (newCount == d.length) {
                            owner.setStorage(d);
                        } else {
                            count = newCount;
                        }
                    } else if (offset == -1) {
                        UnsafeUtils.putDouble(d, index, value);
                        lwm = idx;
                        final int newCount = count + 1;
                        if (newCount == d.length) {
                            owner.setStorage(d);
                        } else {
                            count = newCount;
                        }
                    } else {
                        toSparseProfile.enter(node);
                        writeTransitionToSparse(owner, d, index, value);
                    }
                }
            } else {
                writeSparse(owner, d, index, value);
            }
        }

        public void writeNil(final long index, final InlinedConditionProfile contiguousProfile,
                        final InlinedBranchProfile toSparseProfile, final Node node) {
            final int idx = (int) index;
            final double[] d = this.data;
            if (contiguousProfile.profile(node, lwm >= 0)) {
                final int offset = idx - lwm;
                if (Integer.compareUnsigned(offset, count) >= 0) {
                    return;
                }
                if (offset == count - 1) {
                    count--;
                } else if (offset == 0) {
                    lwm++;
                    count--;
                } else {
                    toSparseProfile.enter(node);
                    writeNilTransitionToSparse(d, index);
                }
            } else {
                if (!isDoubleNilTag(UnsafeUtils.getDouble(d, index))) {
                    UnsafeUtils.putDouble(d, index, DOUBLE_NIL_TAG);
                    if (--count == 0) {
                        lwm = 0;
                    }
                }
            }
        }

        @TruffleBoundary
        private void writeTransitionToSparse(final ArrayObject owner, final double[] d, final long index, final double value) {
            toSparse(d);
            writeSparse(owner, d, index, value);
        }

        private void writeSparse(final ArrayObject owner, final double[] d, final long index, final double value) {
            final double old = UnsafeUtils.getDouble(d, index);
            UnsafeUtils.putDouble(d, index, value);
            if (isDoubleNilTag(old)) {
                final int newCount = count + 1;
                if (newCount == d.length) {
                    owner.setStorage(d);
                } else {
                    count = newCount;
                }
            }
        }

        @TruffleBoundary
        private void writeNilTransitionToSparse(final double[] d, final long index) {
            toSparse(d);
            UnsafeUtils.putDouble(d, index, DOUBLE_NIL_TAG);
            count--;
        }

        @TruffleBoundary
        private void toSparse(final double[] d) {
            assert lwm >= 0;
            if (lwm > 0) {
                Arrays.fill(d, 0, lwm, DOUBLE_NIL_TAG);
            }
            final int hwm = lwm + count;
            if (hwm < d.length) {
                Arrays.fill(d, hwm, d.length, DOUBLE_NIL_TAG);
            }
            lwm = -1;
        }

        private int countNonNilsInRange(final int sliceStart, final int sliceCount) {
            if (lwm >= 0) {
                final int overlapStart = Math.max(sliceStart, lwm);
                final int overlapEnd = Math.min(sliceStart + sliceCount, lwm + count);
                return Math.max(0, overlapEnd - overlapStart);
            } else {
                int nonNils = 0;
                final int end = sliceStart + sliceCount;
                for (int i = sliceStart; i < end; i++) {
                    if (!isDoubleNilTag(data[i])) {
                        nonNils++;
                    }
                }
                return nonNils;
            }
        }

        public void copyIntoEmpty(final ArrayObject rcvr, final int rcvrLength, final int start0, final int copyCount, final int replStart0) {
            if (copyCount <= 0) {
                return;
            }
            final int copiedNonNils = countNonNilsInRange(replStart0, copyCount);
            if (copiedNonNils == 0) {
                return;
            }
            if (copiedNonNils == copyCount) {
                if (copyCount == rcvrLength) {
                    rcvr.setStorage(Arrays.copyOfRange(data, replStart0, replStart0 + copyCount));
                } else {
                    final double[] newStorage = new double[rcvrLength];
                    System.arraycopy(data, replStart0, newStorage, start0, copyCount);
                    rcvr.setStorage(new PartiallyEmptyDouble(newStorage, start0, copyCount));
                }
                return;
            }
            if (lwm >= 0) {
                final int overlapStart = Math.max(replStart0, lwm);
                final int destOverlapStart = start0 + (overlapStart - replStart0);
                final double[] newStorage = new double[rcvrLength];
                System.arraycopy(data, overlapStart, newStorage, destOverlapStart, copiedNonNils);
                rcvr.setStorage(new PartiallyEmptyDouble(newStorage, destOverlapStart, copiedNonNils));
            } else {
                copyIntoEmptySparse(rcvr, rcvrLength, start0, copyCount, replStart0, copiedNonNils);
            }
        }

        @TruffleBoundary
        private void copyIntoEmptySparse(final ArrayObject rcvr, final int rcvrLength, final int start0, final int copyCount,
                        final int replStart0, final int copiedNonNils) {
            final double[] newStorage = new double[rcvrLength];
            if (start0 > 0) {
                Arrays.fill(newStorage, 0, start0, DOUBLE_NIL_TAG);
            }
            System.arraycopy(data, replStart0, newStorage, start0, copyCount);
            final int stop0 = start0 + copyCount;
            if (stop0 < rcvrLength) {
                Arrays.fill(newStorage, stop0, rcvrLength, DOUBLE_NIL_TAG);
            }
            rcvr.setStorage(new PartiallyEmptyDouble(newStorage, -1, copiedNonNils));
        }

        public void replaceFrom(final ArrayObject rcvrOwner, final int start0, final int copyCount, final PartiallyEmptyDouble source, final int replStart0) {
            if (copyCount <= 0 || (this == source && start0 == replStart0)) {
                return;
            }
            final int copiedNonNils = source.countNonNilsInRange(replStart0, copyCount);
            if (lwm >= 0) {
                if (copiedNonNils == 0 && (count == 0 || start0 >= lwm + count || start0 + copyCount <= lwm)) {
                    return;
                }
                if (copiedNonNils == copyCount) {
                    if (count == 0) {
                        System.arraycopy(source.data, replStart0, data, start0, copyCount);
                        if (copyCount == data.length) {
                            rcvrOwner.setStorage(data);
                        } else {
                            lwm = start0;
                            count = copyCount;
                        }
                        return;
                    } else if (start0 <= lwm + count && lwm <= start0 + copyCount) {
                        final int newLwm = Math.min(lwm, start0);
                        final int newCount = Math.max(lwm + count, start0 + copyCount) - newLwm;
                        System.arraycopy(source.data, replStart0, data, start0, copyCount);
                        if (newCount == data.length) {
                            rcvrOwner.setStorage(data);
                        } else {
                            lwm = newLwm;
                            count = newCount;
                        }
                        return;
                    }
                }
            }
            replaceFromSparse(rcvrOwner, start0, copyCount, source, replStart0, copiedNonNils);
        }

        @TruffleBoundary
        private void replaceFromSparse(final ArrayObject rcvrOwner, final int start0, final int copyCount,
                        final PartiallyEmptyDouble source, final int replStart0, final int copiedNonNils) {
            final int oldDestNonNils = countNonNilsInRange(start0, copyCount);
            if (lwm >= 0) {
                toSparse(data);
            }
            if (source.lwm < 0) {
                System.arraycopy(source.data, replStart0, data, start0, copyCount);
            } else if (copiedNonNils == 0) {
                Arrays.fill(data, start0, start0 + copyCount, DOUBLE_NIL_TAG);
            } else {
                final int srcEnd = replStart0 + copyCount;
                final int overlapStart = Math.max(replStart0, source.lwm);
                final int overlapEnd = Math.min(srcEnd, source.lwm + source.count);
                final int leadNils = overlapStart - replStart0;
                if (leadNils > 0) {
                    Arrays.fill(data, start0, start0 + leadNils, DOUBLE_NIL_TAG);
                }
                System.arraycopy(source.data, overlapStart, data, start0 + leadNils, overlapEnd - overlapStart);
                final int copiedSoFar = leadNils + (overlapEnd - overlapStart);
                if (copiedSoFar < copyCount) {
                    Arrays.fill(data, start0 + copiedSoFar, start0 + copyCount, DOUBLE_NIL_TAG);
                }
            }
            final int newCount = count - oldDestNonNils + copiedNonNils;
            if (newCount == data.length) {
                rcvrOwner.setStorage(data);
            } else {
                count = newCount;
                if (newCount == 0) {
                    lwm = 0;
                }
            }
        }

        public void replaceFromPacked(final ArrayObject rcvrOwner, final int start0, final int copyCount, final double[] source, final int replStart0) {
            if (copyCount <= 0) {
                return;
            }
            if (copyCount == data.length) {
                System.arraycopy(source, replStart0, data, 0, copyCount);
                rcvrOwner.setStorage(data);
                return;
            }
            if (lwm >= 0) {
                if (count == 0) {
                    System.arraycopy(source, replStart0, data, start0, copyCount);
                    lwm = start0;
                    count = copyCount;
                    return;
                } else if (start0 <= lwm + count && lwm <= start0 + copyCount) {
                    final int newLwm = Math.min(lwm, start0);
                    final int newCount = Math.max(lwm + count, start0 + copyCount) - newLwm;
                    System.arraycopy(source, replStart0, data, start0, copyCount);
                    if (newCount == data.length) {
                        rcvrOwner.setStorage(data);
                    } else {
                        lwm = newLwm;
                        count = newCount;
                    }
                    return;
                }
                toSparse(data);
                System.arraycopy(source, replStart0, data, start0, copyCount);
                count += copyCount;
                return;
            }
            final int oldDestNonNils = countNonNilsInRange(start0, copyCount);
            System.arraycopy(source, replStart0, data, start0, copyCount);
            final int newCount = count - oldDestNonNils + copyCount;
            if (newCount == data.length) {
                rcvrOwner.setStorage(data);
            } else {
                count = newCount;
            }
        }

        public void copyIntoPacked(final ArrayObject rcvrOwner, final double[] dest, final int start0, final int copyCount, final int replStart0) {
            if (copyCount <= 0) {
                return;
            }
            final int copiedNonNils = countNonNilsInRange(replStart0, copyCount);
            if (copiedNonNils == copyCount) {
                System.arraycopy(data, replStart0, dest, start0, copyCount);
                return;
            }
            final int newDestCount = dest.length - copyCount + copiedNonNils;
            if (newDestCount == 0) {
                rcvrOwner.setStorage(new PartiallyEmptyDouble(dest, 0, 0));
                return;
            }
            if (copiedNonNils == 0) {
                if (start0 == 0) {
                    rcvrOwner.setStorage(new PartiallyEmptyDouble(dest, copyCount, newDestCount));
                    return;
                } else if (start0 + copyCount == dest.length) {
                    rcvrOwner.setStorage(new PartiallyEmptyDouble(dest, 0, start0));
                    return;
                }
            } else if (lwm >= 0 && copyCount == dest.length) {
                final int overlapStart = Math.max(replStart0, lwm);
                final int destOverlapStart = overlapStart - replStart0;
                System.arraycopy(data, overlapStart, dest, destOverlapStart, copiedNonNils);
                rcvrOwner.setStorage(new PartiallyEmptyDouble(dest, destOverlapStart, copiedNonNils));
                return;
            }
            copyIntoPackedSparse(rcvrOwner, dest, start0, copyCount, replStart0, copiedNonNils, newDestCount);
        }

        @TruffleBoundary
        private void copyIntoPackedSparse(final ArrayObject rcvrOwner, final double[] dest, final int start0, final int copyCount,
                        final int replStart0, final int copiedNonNils, final int newDestCount) {
            if (lwm < 0) {
                System.arraycopy(data, replStart0, dest, start0, copyCount);
            } else if (copiedNonNils == 0) {
                Arrays.fill(dest, start0, start0 + copyCount, DOUBLE_NIL_TAG);
            } else {
                final int srcEnd = replStart0 + copyCount;
                final int overlapStart = Math.max(replStart0, lwm);
                final int overlapEnd = Math.min(srcEnd, lwm + count);
                final int leadNils = overlapStart - replStart0;
                if (leadNils > 0) {
                    Arrays.fill(dest, start0, start0 + leadNils, DOUBLE_NIL_TAG);
                }
                System.arraycopy(data, overlapStart, dest, start0 + leadNils, overlapEnd - overlapStart);
                final int copiedSoFar = leadNils + (overlapEnd - overlapStart);
                if (copiedSoFar < copyCount) {
                    Arrays.fill(dest, start0 + copiedSoFar, start0 + copyCount, DOUBLE_NIL_TAG);
                }
            }
            rcvrOwner.setStorage(new PartiallyEmptyDouble(dest, -1, newDestCount));
        }

        public void copyIntoObjectArray(final Object[] target, final int targetOffset,
                        final InlinedConditionProfile contiguousProfile,
                        final InlinedConditionProfile isNilTagProfile, final Node node) {
            final double[] d = this.data;
            final int len = d.length;
            if (contiguousProfile.profile(node, lwm >= 0)) {
                final int start = lwm;
                final int end = start + count;
                if (start > 0) {
                    ArrayUtils.fill(target, targetOffset, targetOffset + start, NilObject.SINGLETON);
                }
                for (int i = start; i < end; i++) {
                    target[targetOffset + i] = d[i];
                }
                if (end < len) {
                    ArrayUtils.fill(target, targetOffset + end, targetOffset + len, NilObject.SINGLETON);
                }
            } else {
                for (int i = 0; i < len; i++) {
                    target[targetOffset + i] = toObjectFromDouble(d[i], isNilTagProfile, node);
                }
            }
        }

        public Object[] toObjectArray(final InlinedConditionProfile contiguousProfile,
                        final InlinedConditionProfile isNilTagProfile, final Node node) {
            final Object[] objects = new Object[data.length];
            copyIntoObjectArray(objects, 0, contiguousProfile, isNilTagProfile, node);
            return objects;
        }

        public void write(final SqueakImageWriter writer) {
            final double[] d = this.data;
            final int len = d.length;
            if (lwm >= 0) {
                final int start = lwm;
                final int end = start + count;
                for (int i = 0; i < start; i++) {
                    writer.writeNil();
                }
                for (int i = start; i < end; i++) {
                    writer.writeSmallFloat(d[i]);
                }
                for (int i = end; i < len; i++) {
                    writer.writeNil();
                }
            } else {
                for (final double item : d) {
                    if (isDoubleNilTag(item)) {
                        writer.writeNil();
                    } else {
                        writer.writeSmallFloat(item);
                    }
                }
            }
        }
    }
}
