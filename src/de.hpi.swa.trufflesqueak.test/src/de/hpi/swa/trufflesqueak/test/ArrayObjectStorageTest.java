/*
 * Copyright (c) 2026 Software Architecture Group, Hasso Plattner Institute
 * Copyright (c) 2026 Oracle and/or its affiliates
 *
 * Licensed under the MIT License.
 */
package de.hpi.swa.trufflesqueak.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import de.hpi.swa.trufflesqueak.model.ArrayObject;
import de.hpi.swa.trufflesqueak.model.BooleanObject;
import de.hpi.swa.trufflesqueak.model.ClassObject;
import de.hpi.swa.trufflesqueak.model.NilObject;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodes.ArrayObjectCopyIntoObjectArrayNode;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodes.ArrayObjectReadNode;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodes.ArrayObjectSizeNode;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodes.ArrayObjectToObjectArrayCopyNode;
import de.hpi.swa.trufflesqueak.nodes.accessing.ArrayObjectNodes.ArrayObjectWriteNode;

/**
 * Tests {@link ArrayObject} storage strategies, including {@code PartiallyEmpty} contiguous
 * {@code (lwm, count)} and sparse modes, {@code Packed} promotion/demotion, sentinel collisions,
 * non-poisoning shared write nodes, conversions, and 64-bit primitive bounds checks.
 */
@SuppressWarnings("static-method")
public final class ArrayObjectStorageTest extends AbstractSqueakTestCaseWithImage {

    private static ClassObject arrayClass() {
        return ((ArrayObject) evaluate("Array new: 0")).getSqueakClass();
    }

    private static ArrayObject newEmptyArray(final int size) {
        return ArrayObject.createEmptyStrategy(arrayClass(), size);
    }

    private static void write(final ArrayObjectWriteNode node, final ArrayObject array, final long index, final Object value) {
        node.execute(node, array, index, value);
    }

    private static Object read(final ArrayObject array, final long index) {
        return ArrayObjectReadNode.executeUncached(array, index);
    }

    private static void assertElementEquals(final Object expected, final Object actual) {
        if (expected instanceof Double ed && actual instanceof Double ad) {
            assertEquals(Double.doubleToRawLongBits(ed), Double.doubleToRawLongBits(ad));
        } else {
            assertEquals(expected, actual);
        }
    }

    private static void assertElements(final ArrayObject array, final Object... expected) {
        assertEquals(expected.length, ArrayObjectSizeNode.executeUncached(array));
        for (int i = 0; i < expected.length; i++) {
            assertElementEquals(expected[i], read(array, i));
        }
    }

    @Test
    public void testSingleElementDirectToPacked() {
        final ArrayObjectWriteNode writeNode = ArrayObjectWriteNode.create();

        final ArrayObject longArray = newEmptyArray(1);
        assertTrue(longArray.isEmptyType());
        write(writeNode, longArray, 0, 42L);
        assertTrue(longArray.isLongType());
        assertElements(longArray, 42L);

        write(writeNode, longArray, 0, NilObject.SINGLETON);
        assertTrue(longArray.isPartiallyEmptyLongType());
        assertElements(longArray, NilObject.SINGLETON);

        write(writeNode, longArray, 0, 0L);
        assertTrue(longArray.isLongType());
        assertElements(longArray, 0L);

        final ArrayObject doubleArray = newEmptyArray(1);
        write(writeNode, doubleArray, 0, 3.14);
        assertTrue(doubleArray.isDoubleType());
        assertElements(doubleArray, 3.14);

        write(writeNode, doubleArray, 0, NilObject.SINGLETON);
        assertTrue(doubleArray.isPartiallyEmptyDoubleType());
        assertElements(doubleArray, NilObject.SINGLETON);

        write(writeNode, doubleArray, 0, -0.0);
        assertTrue(doubleArray.isDoubleType());
        assertElements(doubleArray, -0.0);
    }

    @Test
    public void testLongContiguousFillsAndPromotion() {
        final ArrayObjectWriteNode writeNode = ArrayObjectWriteNode.create();

        /* Forward fill (including 0L). */
        final ArrayObject forward = newEmptyArray(4);
        write(writeNode, forward, 0, 0L);
        assertTrue(forward.isPartiallyEmptyLongType());
        assertElements(forward, 0L, NilObject.SINGLETON, NilObject.SINGLETON, NilObject.SINGLETON);
        write(writeNode, forward, 1, 10L);
        write(writeNode, forward, 2, 20L);
        assertTrue(forward.isPartiallyEmptyLongType());
        write(writeNode, forward, 3, 30L);
        assertTrue(forward.isLongType());
        assertElements(forward, 0L, 10L, 20L, 30L);

        /* Reverse fill. */
        final ArrayObject reverse = newEmptyArray(4);
        for (int i = 3; i > 0; i--) {
            write(writeNode, reverse, i, (long) i * 10);
            assertTrue(reverse.isPartiallyEmptyLongType());
        }
        write(writeNode, reverse, 0, 0L);
        assertTrue(reverse.isLongType());
        assertElements(reverse, 0L, 10L, 20L, 30L);

        /* Middle-out fill. */
        final ArrayObject middle = newEmptyArray(4);
        write(writeNode, middle, 2, 20L);
        write(writeNode, middle, 3, 30L);
        write(writeNode, middle, 1, 10L);
        assertTrue(middle.isPartiallyEmptyLongType());
        assertElements(middle, NilObject.SINGLETON, 10L, 20L, 30L);
        write(writeNode, middle, 0, 0L);
        assertTrue(middle.isLongType());
        assertElements(middle, 0L, 10L, 20L, 30L);
    }

    @Test
    public void testDoubleContiguousFillsAndPromotion() {
        final ArrayObjectWriteNode writeNode = ArrayObjectWriteNode.create();

        /* Forward fill with edge IEEE-754 bit patterns that do not collide with DOUBLE_NIL_TAG. */
        final ArrayObject forward = newEmptyArray(5);
        write(writeNode, forward, 0, +0.0);
        write(writeNode, forward, 1, -0.0);
        write(writeNode, forward, 2, Double.NaN);
        write(writeNode, forward, 3, Double.POSITIVE_INFINITY);
        assertTrue(forward.isPartiallyEmptyDoubleType());
        assertElements(forward, +0.0, -0.0, Double.NaN, Double.POSITIVE_INFINITY, NilObject.SINGLETON);
        write(writeNode, forward, 4, Double.NEGATIVE_INFINITY);
        assertTrue(forward.isDoubleType());
        assertElements(forward, +0.0, -0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);

        /* Middle-out fill. */
        final ArrayObject middle = newEmptyArray(3);
        write(writeNode, middle, 1, 1.5);
        write(writeNode, middle, 0, 0.5);
        assertTrue(middle.isPartiallyEmptyDoubleType());
        write(writeNode, middle, 2, 2.5);
        assertTrue(middle.isDoubleType());
        assertElements(middle, 0.5, 1.5, 2.5);
    }

    @Test
    public void testFifoDequeAndDraining() {
        final ArrayObjectWriteNode writeNode = ArrayObjectWriteNode.create();

        /* Long FIFO starting partway in (like OrderedCollection>>#reset). */
        final ArrayObject longFifo = newEmptyArray(6);
        write(writeNode, longFifo, 2, 10L);
        write(writeNode, longFifo, 3, 0L);
        write(writeNode, longFifo, 4, 30L);
        /* Dequeue head, prepend head, pop tail. */
        write(writeNode, longFifo, 2, NilObject.SINGLETON);
        assertElements(longFifo, NilObject.SINGLETON, NilObject.SINGLETON, NilObject.SINGLETON, 0L, 30L, NilObject.SINGLETON);
        write(writeNode, longFifo, 2, 99L);
        write(writeNode, longFifo, 4, NilObject.SINGLETON);
        assertElements(longFifo, NilObject.SINGLETON, NilObject.SINGLETON, 99L, 0L, NilObject.SINGLETON, NilObject.SINGLETON);
        /* Drain completely to count == 0 and write nil outside window. */
        write(writeNode, longFifo, 2, NilObject.SINGLETON);
        write(writeNode, longFifo, 3, NilObject.SINGLETON);
        write(writeNode, longFifo, 0, NilObject.SINGLETON);
        write(writeNode, longFifo, 5, NilObject.SINGLETON);
        assertTrue(longFifo.isPartiallyEmptyLongType());
        assertElements(longFifo, NilObject.SINGLETON, NilObject.SINGLETON, NilObject.SINGLETON, NilObject.SINGLETON, NilObject.SINGLETON, NilObject.SINGLETON);
        /* Re-anchor at a new index and expand to full capacity. */
        write(writeNode, longFifo, 4, 40L);
        write(writeNode, longFifo, 5, 50L);
        write(writeNode, longFifo, 3, 30L);
        write(writeNode, longFifo, 2, 20L);
        write(writeNode, longFifo, 1, 10L);
        assertTrue(longFifo.isPartiallyEmptyLongType());
        write(writeNode, longFifo, 0, 0L);
        assertTrue(longFifo.isLongType());
        assertElements(longFifo, 0L, 10L, 20L, 30L, 40L, 50L);

        /* Double FIFO drain and re-anchor. */
        final ArrayObject doubleFifo = newEmptyArray(4);
        write(writeNode, doubleFifo, 1, 1.5);
        write(writeNode, doubleFifo, 2, 2.5);
        write(writeNode, doubleFifo, 1, NilObject.SINGLETON);
        write(writeNode, doubleFifo, 2, NilObject.SINGLETON);
        assertTrue(doubleFifo.isPartiallyEmptyDoubleType());
        write(writeNode, doubleFifo, 3, 3.5);
        write(writeNode, doubleFifo, 2, 2.5);
        write(writeNode, doubleFifo, 1, 1.5);
        write(writeNode, doubleFifo, 0, 0.5);
        assertTrue(doubleFifo.isDoubleType());
        assertElements(doubleFifo, 0.5, 1.5, 2.5, 3.5);
    }

    @Test
    public void testPackedDemotionAndSparsePromotion() {
        final ArrayObjectWriteNode writeNode = ArrayObjectWriteNode.create();

        /* PackedLong -> end demotion -> re-promotion -> interior sparse demotion -> re-promotion. */
        final ArrayObject longs = newEmptyArray(4);
        for (int i = 0; i < 4; i++) {
            write(writeNode, longs, i, (long) (i + 1) * 10);
        }
        assertTrue(longs.isLongType());

        /* Demote at head and tail, then refill. */
        write(writeNode, longs, 0, NilObject.SINGLETON);
        assertTrue(longs.isPartiallyEmptyLongType());
        write(writeNode, longs, 0, 10L);
        assertTrue(longs.isLongType());

        write(writeNode, longs, 3, NilObject.SINGLETON);
        assertTrue(longs.isPartiallyEmptyLongType());
        write(writeNode, longs, 3, 40L);
        assertTrue(longs.isLongType());

        /* Demote at interior slot (switches to sparse), overwrite existing & nil slots, then refill. */
        write(writeNode, longs, 1, NilObject.SINGLETON);
        assertTrue(longs.isPartiallyEmptyLongType());
        write(writeNode, longs, 2, 300L);
        write(writeNode, longs, 1, NilObject.SINGLETON);
        write(writeNode, longs, 0, NilObject.SINGLETON);
        assertElements(longs, NilObject.SINGLETON, NilObject.SINGLETON, 300L, 40L);
        write(writeNode, longs, 0, 100L);
        assertTrue(longs.isPartiallyEmptyLongType());
        write(writeNode, longs, 1, 200L);
        assertTrue(longs.isLongType());
        assertElements(longs, 100L, 200L, 300L, 40L);

        /* Out-of-order jump from Empty -> sparse -> Packed (Long). */
        final ArrayObject sparseLong = newEmptyArray(4);
        write(writeNode, sparseLong, 0, 0L);
        write(writeNode, sparseLong, 3, 30L);
        assertTrue(sparseLong.isPartiallyEmptyLongType());
        assertElements(sparseLong, 0L, NilObject.SINGLETON, NilObject.SINGLETON, 30L);
        write(writeNode, sparseLong, 1, 10L);
        assertTrue(sparseLong.isPartiallyEmptyLongType());
        write(writeNode, sparseLong, 2, 20L);
        assertTrue(sparseLong.isLongType());
        assertElements(sparseLong, 0L, 10L, 20L, 30L);

        /* Out-of-order jump and interior demotion (Double). */
        final ArrayObject sparseDouble = newEmptyArray(4);
        write(writeNode, sparseDouble, 0, 0.0);
        write(writeNode, sparseDouble, 3, 3.5);
        assertTrue(sparseDouble.isPartiallyEmptyDoubleType());
        assertElements(sparseDouble, 0.0, NilObject.SINGLETON, NilObject.SINGLETON, 3.5);
        write(writeNode, sparseDouble, 1, 1.5);
        write(writeNode, sparseDouble, 2, 2.5);
        assertTrue(sparseDouble.isDoubleType());
        write(writeNode, sparseDouble, 2, NilObject.SINGLETON);
        assertTrue(sparseDouble.isPartiallyEmptyDoubleType());
        assertElements(sparseDouble, 0.0, 1.5, NilObject.SINGLETON, 3.5);
        write(writeNode, sparseDouble, 2, 2.5);
        assertTrue(sparseDouble.isDoubleType());
    }

    @Test
    public void testSentinelCollisionsAndCharacterFallback() {
        final ArrayObjectWriteNode writeNode = ArrayObjectWriteNode.create();

        /* LONG_NIL_TAG collision from Empty, Packed, contiguous PartiallyEmpty, and sparse PartiallyEmpty. */
        final ArrayObject emptyLongClash = newEmptyArray(2);
        write(writeNode, emptyLongClash, 0, ArrayObject.LONG_NIL_TAG);
        assertTrue(emptyLongClash.isObjectType());
        assertElements(emptyLongClash, ArrayObject.LONG_NIL_TAG, NilObject.SINGLETON);

        final ArrayObject packedLongClash = newEmptyArray(2);
        write(writeNode, packedLongClash, 0, Long.MIN_VALUE);
        write(writeNode, packedLongClash, 1, Long.MAX_VALUE);
        assertTrue(packedLongClash.isLongType());
        write(writeNode, packedLongClash, 1, ArrayObject.LONG_NIL_TAG);
        assertTrue(packedLongClash.isObjectType());
        assertElements(packedLongClash, Long.MIN_VALUE, ArrayObject.LONG_NIL_TAG);

        final ArrayObject peLongClash = newEmptyArray(3);
        write(writeNode, peLongClash, 1, 7L);
        assertTrue(peLongClash.isPartiallyEmptyLongType());
        write(writeNode, peLongClash, 2, ArrayObject.LONG_NIL_TAG);
        assertTrue(peLongClash.isObjectType());
        assertElements(peLongClash, NilObject.SINGLETON, 7L, ArrayObject.LONG_NIL_TAG);

        final ArrayObject sparseLongClash = newEmptyArray(4);
        write(writeNode, sparseLongClash, 0, 1L);
        write(writeNode, sparseLongClash, 3, 3L);
        write(writeNode, sparseLongClash, 1, ArrayObject.LONG_NIL_TAG);
        assertTrue(sparseLongClash.isObjectType());
        assertElements(sparseLongClash, 1L, ArrayObject.LONG_NIL_TAG, NilObject.SINGLETON, 3L);

        /* DOUBLE_NIL_TAG collision from Empty, Packed, contiguous PartiallyEmpty, and sparse PartiallyEmpty. */
        final ArrayObject emptyDoubleClash = newEmptyArray(2);
        write(writeNode, emptyDoubleClash, 0, ArrayObject.DOUBLE_NIL_TAG);
        assertTrue(emptyDoubleClash.isObjectType());
        assertElements(emptyDoubleClash, ArrayObject.DOUBLE_NIL_TAG, NilObject.SINGLETON);

        final ArrayObject packedDoubleClash = newEmptyArray(2);
        write(writeNode, packedDoubleClash, 0, 1.5);
        write(writeNode, packedDoubleClash, 1, 2.5);
        assertTrue(packedDoubleClash.isDoubleType());
        write(writeNode, packedDoubleClash, 0, ArrayObject.DOUBLE_NIL_TAG);
        assertTrue(packedDoubleClash.isObjectType());
        assertElements(packedDoubleClash, ArrayObject.DOUBLE_NIL_TAG, 2.5);

        final ArrayObject peDoubleClash = newEmptyArray(3);
        write(writeNode, peDoubleClash, 1, 1.5);
        write(writeNode, peDoubleClash, 0, ArrayObject.DOUBLE_NIL_TAG);
        assertTrue(peDoubleClash.isObjectType());
        assertElements(peDoubleClash, ArrayObject.DOUBLE_NIL_TAG, 1.5, NilObject.SINGLETON);

        final ArrayObject sparseDoubleClash = newEmptyArray(4);
        write(writeNode, sparseDoubleClash, 0, 1.5);
        write(writeNode, sparseDoubleClash, 3, 3.5);
        write(writeNode, sparseDoubleClash, 2, ArrayObject.DOUBLE_NIL_TAG);
        assertTrue(sparseDoubleClash.isObjectType());
        assertElements(sparseDoubleClash, 1.5, NilObject.SINGLETON, ArrayObject.DOUBLE_NIL_TAG, 3.5);

        /* Character writes generalize directly to Object[]. */
        final ArrayObject charFromEmpty = newEmptyArray(2);
        write(writeNode, charFromEmpty, 0, 'a');
        assertTrue(charFromEmpty.isObjectType());
        assertElements(charFromEmpty, 'a', NilObject.SINGLETON);

        final ArrayObject charFromBool = newEmptyArray(2);
        write(writeNode, charFromBool, 0, BooleanObject.TRUE);
        assertTrue(charFromBool.isBooleanType());
        write(writeNode, charFromBool, 1, 'z');
        assertTrue(charFromBool.isObjectType());
        assertElements(charFromBool, BooleanObject.TRUE, 'z');
    }

    @Test
    public void testSharedWriteNodeDoesNotPoisonSpecializations() {
        final ArrayObjectWriteNode sharedNode = ArrayObjectWriteNode.create();

        /* Force every strategy to generalize to Object[] through the same writeNode. */
        write(sharedNode, newEmptyArray(2), 0, "poisonEmpty");

        final ArrayObject poisonBool = newEmptyArray(2);
        write(sharedNode, poisonBool, 0, BooleanObject.TRUE);
        write(sharedNode, poisonBool, 1, "poisonBool");
        assertTrue(poisonBool.isObjectType());

        final ArrayObject poisonPeLong = newEmptyArray(2);
        write(sharedNode, poisonPeLong, 0, 1L);
        write(sharedNode, poisonPeLong, 1, "poisonPeLong");
        assertTrue(poisonPeLong.isObjectType());

        final ArrayObject poisonPackedLong = newEmptyArray(1);
        write(sharedNode, poisonPackedLong, 0, 1L);
        assertTrue(poisonPackedLong.isLongType());
        write(sharedNode, poisonPackedLong, 0, "poisonPackedLong");
        assertTrue(poisonPackedLong.isObjectType());

        final ArrayObject poisonPeDouble = newEmptyArray(2);
        write(sharedNode, poisonPeDouble, 0, 1.5);
        write(sharedNode, poisonPeDouble, 1, "poisonPeDouble");
        assertTrue(poisonPeDouble.isObjectType());

        final ArrayObject poisonPackedDouble = newEmptyArray(1);
        write(sharedNode, poisonPackedDouble, 0, 1.5);
        assertTrue(poisonPackedDouble.isDoubleType());
        write(sharedNode, poisonPackedDouble, 0, "poisonPackedDouble");
        assertTrue(poisonPackedDouble.isObjectType());

        /* Fresh arrays passing through the exact same writeNode must still specialize. */
        final ArrayObject freshBool = newEmptyArray(2);
        write(sharedNode, freshBool, 0, BooleanObject.FALSE);
        write(sharedNode, freshBool, 1, BooleanObject.TRUE);
        assertTrue(freshBool.isBooleanType());
        assertElements(freshBool, BooleanObject.FALSE, BooleanObject.TRUE);

        final ArrayObject freshLong = newEmptyArray(2);
        write(sharedNode, freshLong, 0, 10L);
        assertTrue(freshLong.isPartiallyEmptyLongType());
        write(sharedNode, freshLong, 1, 20L);
        assertTrue(freshLong.isLongType());
        assertElements(freshLong, 10L, 20L);

        final ArrayObject freshDouble = newEmptyArray(2);
        write(sharedNode, freshDouble, 0, 1.5);
        assertTrue(freshDouble.isPartiallyEmptyDoubleType());
        write(sharedNode, freshDouble, 1, 2.5);
        assertTrue(freshDouble.isDoubleType());
        assertElements(freshDouble, 1.5, 2.5);
    }

    @Test
    public void testUncachedWriteNodeSpecializesProperly() {
        final ArrayObject packedLong = newEmptyArray(3);
        ArrayObjectWriteNode.executeUncached(packedLong, 0, 1L);
        ArrayObjectWriteNode.executeUncached(packedLong, 1, 2L);
        ArrayObjectWriteNode.executeUncached(packedLong, 2, 3L);
        assertTrue(packedLong.isLongType());
        assertElements(packedLong, 1L, 2L, 3L);

        final ArrayObject peLong = newEmptyArray(3);
        ArrayObjectWriteNode.executeUncached(peLong, 0, NilObject.SINGLETON);
        ArrayObjectWriteNode.executeUncached(peLong, 1, 10L);
        ArrayObjectWriteNode.executeUncached(peLong, 2, 20L);
        assertTrue(peLong.isPartiallyEmptyLongType());
        assertElements(peLong, NilObject.SINGLETON, 10L, 20L);

        final ArrayObject sparseLong = newEmptyArray(3);
        ArrayObjectWriteNode.executeUncached(sparseLong, 0, 10L);
        ArrayObjectWriteNode.executeUncached(sparseLong, 1, NilObject.SINGLETON);
        ArrayObjectWriteNode.executeUncached(sparseLong, 2, 20L);
        assertTrue(sparseLong.isPartiallyEmptyLongType());
        assertElements(sparseLong, 10L, NilObject.SINGLETON, 20L);

        final ArrayObject packedDouble = newEmptyArray(2);
        ArrayObjectWriteNode.executeUncached(packedDouble, 0, 1.5);
        ArrayObjectWriteNode.executeUncached(packedDouble, 1, 2.5);
        assertTrue(packedDouble.isDoubleType());
        assertElements(packedDouble, 1.5, 2.5);

        final ArrayObject booleans = newEmptyArray(3);
        ArrayObjectWriteNode.executeUncached(booleans, 0, BooleanObject.TRUE);
        ArrayObjectWriteNode.executeUncached(booleans, 1, BooleanObject.FALSE);
        ArrayObjectWriteNode.executeUncached(booleans, 2, NilObject.SINGLETON);
        assertTrue(booleans.isBooleanType());
        assertElements(booleans, BooleanObject.TRUE, BooleanObject.FALSE, NilObject.SINGLETON);

        final ArrayObject chars = newEmptyArray(2);
        ArrayObjectWriteNode.executeUncached(chars, 0, 'x');
        ArrayObjectWriteNode.executeUncached(chars, 1, 'y');
        assertTrue(chars.isObjectType());
        assertElements(chars, 'x', 'y');
    }

    @Test
    public void testObjectArrayConversionsAndBecome() {
        final ArrayObjectWriteNode writeNode = ArrayObjectWriteNode.create();

        /* Contiguous PartiallyEmptyLong with leading and trailing nils. */
        final ArrayObject peLong = newEmptyArray(4);
        write(writeNode, peLong, 1, 10L);
        write(writeNode, peLong, 2, 20L);
        assertConversionMatches(peLong, NilObject.SINGLETON, 10L, 20L, NilObject.SINGLETON);

        /* Sparse PartiallyEmptyLong. */
        final ArrayObject sparseLong = newEmptyArray(4);
        write(writeNode, sparseLong, 0, 1L);
        write(writeNode, sparseLong, 2, 3L);
        assertConversionMatches(sparseLong, 1L, NilObject.SINGLETON, 3L, NilObject.SINGLETON);

        /* Contiguous & sparse PartiallyEmptyDouble. */
        final ArrayObject peDouble = newEmptyArray(4);
        write(writeNode, peDouble, 1, 1.5);
        write(writeNode, peDouble, 2, 2.5);
        assertConversionMatches(peDouble, NilObject.SINGLETON, 1.5, 2.5, NilObject.SINGLETON);

        final ArrayObject sparseDouble = newEmptyArray(4);
        write(writeNode, sparseDouble, 0, 0.5);
        write(writeNode, sparseDouble, 3, 3.5);
        assertConversionMatches(sparseDouble, 0.5, NilObject.SINGLETON, NilObject.SINGLETON, 3.5);

        /* Two-way become: across strategies and lengths. */
        final ArrayObject packedDouble = newEmptyArray(2);
        write(writeNode, packedDouble, 0, 7.5);
        write(writeNode, packedDouble, 1, 8.5);
        assertTrue(packedDouble.isDoubleType());

        peLong.become(packedDouble);
        assertTrue(peLong.isDoubleType());
        assertElements(peLong, 7.5, 8.5);
        assertTrue(packedDouble.isPartiallyEmptyLongType());
        assertElements(packedDouble, NilObject.SINGLETON, 10L, 20L, NilObject.SINGLETON);
    }

    private static void assertConversionMatches(final ArrayObject array, final Object... expected) {
        final Object[] copied = ArrayObjectToObjectArrayCopyNode.executeUncached(array);
        assertEquals(expected.length, copied.length);
        for (int i = 0; i < expected.length; i++) {
            assertElementEquals(expected[i], copied[i]);
        }

        final int offset = 2;
        final Object sentinel = "guard";
        final Object[] target = new Object[expected.length + offset + 1];
        for (int i = 0; i < target.length; i++) {
            target[i] = sentinel;
        }
        ArrayObjectCopyIntoObjectArrayNode.create(offset).execute(target, array);
        assertSame(sentinel, target[0]);
        assertSame(sentinel, target[1]);
        for (int i = 0; i < expected.length; i++) {
            assertElementEquals(expected[i], target[offset + i]);
        }
        assertSame(sentinel, target[offset + expected.length]);
    }

    @Test
    public void testSmalltalkCollectionsShallowCopyAndSharedSite() {
        /* collect: on numbers produces PackedLong / PackedDouble. */
        final ArrayObject collectedLongs = (ArrayObject) evaluate("(1 to: 10) asArray collect: [:i | i * 2]");
        assertTrue(collectedLongs.isLongType());
        assertEquals(10, collectedLongs.size());

        final ArrayObject collectedDoubles = (ArrayObject) evaluate("(1 to: 10) asArray collect: [:i | i asFloat + 0.5]");
        assertTrue(collectedDoubles.isDoubleType());
        assertEquals(10, collectedDoubles.size());

        /* WriteStream fills backing Array from PartiallyEmptyLong to PackedLong. */
        final ArrayObject streamHalf = (ArrayObject) evaluate("| a ws | a := Array new: 6. ws := WriteStream on: a. 1 to: 3 do: [:i | ws nextPut: i]. a");
        assertTrue(streamHalf.isPartiallyEmptyLongType());
        assertElements(streamHalf, 1L, 2L, 3L, NilObject.SINGLETON, NilObject.SINGLETON, NilObject.SINGLETON);

        final ArrayObject streamFull = (ArrayObject) evaluate("| a ws | a := Array new: 6. ws := WriteStream on: a. 1 to: 6 do: [:i | ws nextPut: i]. a");
        assertTrue(streamFull.isLongType());
        assertElements(streamFull, 1L, 2L, 3L, 4L, 5L, 6L);

        /* OrderedCollection FIFO stays PartiallyEmptyLong / PartiallyEmptyDouble. */
        final ArrayObject ocLongBacking = (ArrayObject) evaluate(String.join(" ",
                        "| oc | oc := OrderedCollection new.",
                        "1 to: 5 do: [:i | oc addLast: i].",
                        "oc removeFirst; addFirst: 0; removeLast.",
                        "oc instVarNamed: #array"));
        assertTrue(ocLongBacking.isPartiallyEmptyLongType());

        final ArrayObject ocDoubleBacking = (ArrayObject) evaluate(String.join(" ",
                        "| oc | oc := OrderedCollection new.",
                        "1 to: 5 do: [:i | oc addLast: i asFloat + 0.25].",
                        "oc removeFirst; addFirst: 0.25; removeLast.",
                        "oc instVarNamed: #array"));
        assertTrue(ocDoubleBacking.isPartiallyEmptyDoubleType());

        /* Character arrays use Object[]. */
        final ArrayObject charArray = (ArrayObject) evaluate("Array with: $a with: $b");
        assertTrue(charArray.isObjectType());
        assertElements(charArray, 'a', 'b');

        /* shallowCopy isolation for PartiallyEmptyLong (mutating copy must not affect original). */
        final ArrayObject copyCheck = (ArrayObject) evaluate(String.join(" ",
                        "| orig copy |",
                        "orig := Array new: 4.",
                        "orig at: 2 put: 10; at: 3 put: 20.",
                        "copy := orig shallowCopy.",
                        "copy at: 1 put: 5; at: 4 put: 30.",
                        "copy at: 2 put: #mutated.",
                        "orig"));
        assertTrue(copyCheck.isPartiallyEmptyLongType());
        assertElements(copyCheck, NilObject.SINGLETON, 10L, 20L, NilObject.SINGLETON);

        /* Shared Smalltalk at:put: site does not poison later homogeneous arrays. */
        final ArrayObject afterSharedSite = (ArrayObject) evaluate(String.join(" ",
                        "| put a b |",
                        "put := [:arr :i :v | arr at: i put: v].",
                        "a := Array new: 2. put value: a value: 1 value: 10. put value: a value: 2 value: #object.",
                        "b := Array new: 3. 1 to: 3 do: [:i | put value: b value: i value: i * 10].",
                        "b"));
        assertTrue(afterSharedSite.isLongType());
        assertElements(afterSharedSite, 10L, 20L, 30L);
    }

    @Test
    public void testBasicAtAndAtPut64BitBoundsChecks() {
        assertTrue((boolean) evaluate(String.join(" ",
                        "| arrays badIndices |",
                        "arrays := {",
                        "    Array new: 4.",
                        "    (Array new: 4) at: 1 put: true; yourself.",
                        "    (Array new: 4) at: 2 put: 10; yourself.",
                        "    #(1 2 3 4) copy.",
                        "    (Array new: 4) at: 2 put: 1.5; yourself.",
                        "    #(1.5 2.5 3.5 4.5) copy.",
                        "    #(a b c d) copy",
                        "}.",
                        "badIndices := {0. -1. 5. 16r100000001. -16r100000000}.",
                        "arrays allSatisfy: [:arr |",
                        "    badIndices allSatisfy: [:idx |",
                        "        ([arr basicAt: idx. false] on: Error do: [:e | true])",
                        "            and: [[arr basicAt: idx put: 1. false] on: Error do: [:e | true]]]]")));
    }

    @Test
    public void testReplaceFromToOrderedCollectionGrowAndCharShim() {
        /* Partial copy from PackedLong / PackedDouble into Empty must wrap as PartiallyEmpty. */
        final ArrayObject grown = (ArrayObject) evaluate(String.join(" ",
                        "| src dst |",
                        "src := Array with: 10 with: 20.",
                        "dst := Array new: 5.",
                        "dst replaceFrom: 1 to: 2 with: src startingAt: 1.",
                        "dst"));
        assertTrue(grown.isPartiallyEmptyLongType());
        assertElements(grown, 10L, 20L, NilObject.SINGLETON, NilObject.SINGLETON, NilObject.SINGLETON);

        final ArrayObject grownDouble = (ArrayObject) evaluate(String.join(" ",
                        "| src dst |",
                        "src := Array with: 1.5 with: 2.5.",
                        "dst := Array new: 4.",
                        "dst replaceFrom: 2 to: 3 with: src startingAt: 1.",
                        "dst"));
        assertTrue(grownDouble.isPartiallyEmptyDoubleType());
        assertElements(grownDouble, NilObject.SINGLETON, 1.5, 2.5, NilObject.SINGLETON);

        /* Exact sequence from OrderedCollectionTest>>#testAtIfAbsentPut. */
        assertTrue((boolean) evaluate(String.join(" ",
                        "| c |",
                        "c := #(1 2 3 4) asOrderedCollection.",
                        "(c at: 2 ifAbsentPut: [5]) = 2",
                        "    and: [(c at: 5 ifAbsentPut: [5]) = 5",
                        "    and: [(c at: 7 ifAbsentPut: [6]) = 6",
                        "    and: [c asArray = #(1 2 3 4 5 nil 6)]]]")));

        /* Overlapping in-place self-copy on PartiallyEmptyLong and PartiallyEmptyDouble (Primitive 105). */
        final ArrayObject selfShiftedLong = (ArrayObject) evaluate(String.join(" ",
                        "| a | a := Array new: 6.",
                        "a at: 3 put: 10; at: 4 put: 20; at: 5 put: 30.",
                        "a replaceFrom: 1 to: 3 with: a startingAt: 3.",
                        "a"));
        assertTrue(selfShiftedLong.isPartiallyEmptyLongType());
        assertElements(selfShiftedLong, 10L, 20L, 30L, 20L, 30L, NilObject.SINGLETON);

        final ArrayObject selfShiftedDouble = (ArrayObject) evaluate(String.join(" ",
                        "| a | a := Array new: 5.",
                        "a at: 3 put: 1.5; at: 4 put: 2.5.",
                        "a replaceFrom: 1 to: 3 with: a startingAt: 2.",
                        "a"));
        assertTrue(selfShiftedDouble.isPartiallyEmptyDoubleType());
        assertElements(selfShiftedDouble, NilObject.SINGLETON, 1.5, 2.5, 2.5, NilObject.SINGLETON);

        /* Compatibility shim for TruffleSqueakUtilities class>>#arrayStatistics. */
        assertFalse(grown.isCharType());
    }

    @Test
    public void testCrossStorageReplaceFromTo() {
        /* PartiallyEmptyLong <- PackedLong (partial append and full promotion). */
        final ArrayObject peLong = (ArrayObject) evaluate(String.join(" ",
                        "| dst src |",
                        "dst := Array new: 5. dst at: 1 put: 10.",
                        "src := Array with: 20 with: 30.",
                        "dst replaceFrom: 2 to: 3 with: src startingAt: 1.",
                        "dst"));
        assertTrue(peLong.isPartiallyEmptyLongType());
        assertElements(peLong, 10L, 20L, 30L, NilObject.SINGLETON, NilObject.SINGLETON);

        final ArrayObject promotedLong = (ArrayObject) evaluate(String.join(" ",
                        "| dst src |",
                        "dst := Array new: 4. dst at: 1 put: 10; at: 2 put: 20.",
                        "src := Array with: 30 with: 40.",
                        "dst replaceFrom: 3 to: 4 with: src startingAt: 1.",
                        "dst"));
        assertTrue(promotedLong.isLongType());
        assertElements(promotedLong, 10L, 20L, 30L, 40L);

        /* PackedLong <- PartiallyEmptyLong (dense slice stays packed; nil-containing slice demotes). */
        final ArrayObject staysPackedLong = (ArrayObject) evaluate(String.join(" ",
                        "| dst src |",
                        "dst := Array with: 1 with: 2 with: 3.",
                        "src := Array new: 5. src at: 2 put: 20; at: 3 put: 30.",
                        "dst replaceFrom: 2 to: 3 with: src startingAt: 2.",
                        "dst"));
        assertTrue(staysPackedLong.isLongType());
        assertElements(staysPackedLong, 1L, 20L, 30L);

        final ArrayObject demotedLong = (ArrayObject) evaluate(String.join(" ",
                        "| dst src |",
                        "dst := Array with: 1 with: 2 with: 3.",
                        "src := Array new: 5. src at: 2 put: 20.",
                        "dst replaceFrom: 2 to: 3 with: src startingAt: 2.",
                        "dst"));
        assertTrue(demotedLong.isPartiallyEmptyLongType());
        assertElements(demotedLong, 1L, 20L, NilObject.SINGLETON);

        /* PartiallyEmptyDouble <-> PackedDouble. */
        final ArrayObject promotedDouble = (ArrayObject) evaluate(String.join(" ",
                        "| dst src |",
                        "dst := Array new: 3. dst at: 1 put: 1.5.",
                        "src := Array with: 2.5 with: 3.5.",
                        "dst replaceFrom: 2 to: 3 with: src startingAt: 1.",
                        "dst"));
        assertTrue(promotedDouble.isDoubleType());
        assertElements(promotedDouble, 1.5, 2.5, 3.5);
    }
}
