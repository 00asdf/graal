/*
 * Copyright (c) 2026, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * The Universal Permissive License (UPL), Version 1.0
 *
 * Subject to the condition set forth below, permission is hereby granted to any
 * person obtaining a copy of this software, associated documentation and/or
 * data (collectively the "Software"), free of charge and under any and all
 * copyright rights in the Software, and any and all patent rights owned or
 * freely licensable by each licensor hereunder covering either (i) the
 * unmodified Software as contributed to or provided by such licensor, or (ii)
 * the Larger Works (as defined below), to deal in both
 *
 * (a) the Software, and
 *
 * (b) any piece of software and/or hardware listed in the lrgrwrks.txt file if
 * one is included with the Software each a "Larger Work" to which the Software
 * is contributed by such licensors),
 *
 * without restriction, including without limitation the rights to copy, create
 * derivative works of, display, perform, and distribute the Software and make,
 * use, sell, offer for sale, import, export, have made, and have sold the
 * Software and the Larger Work(s), and to sublicense the foregoing rights on
 * either these or other terms.
 *
 * This license is subject to the following condition:
 *
 * The above copyright notice and either this complete permission notice or at a
 * minimum a reference to the UPL must be included in all copies or substantial
 * portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.oracle.truffle.api.bytecode.aot.metadata;

/**
 * Describes one custom operation (the quickening root of a custom instruction) and the layout of
 * its specialization state. A {@code *WordOffsetIdx} is an index into
 * {@link OpcodeInfo#stateImms()}, which holds the offset of the state word in the instruction; -1
 * means the bit or field does not exist.
 *
 * @param name operation name
 * @param operationClass the class declaring the specializations, or {@code null} if it is not
 *            accessible from the generated code
 * @param isCustomReturn whether the operation is annotated with {@code @Return}
 * @param isCustomYield whether the operation is annotated with {@code @Yield}
 * @param dynamicOperands number of operands popped from the stack
 * @param producesValue whether a result is pushed
 * @param stateInBytecode whether the state words are stored in the bytecode (see
 *            {@link OpcodeInfo#stateImms()}) instead of the cached node
 * @param specializations specializations in declaration order
 * @param implicitCasts implicit cast state per operand
 * @param aotPreparedWordOffsetIdx state word of the AOTPrepared bit
 * @param aotPreparedMask mask of the AOTPrepared bit, 0 if there is none
 */
public record OperationInfo(String name, Class<?> operationClass, boolean isCustomReturn, boolean isCustomYield,
                int dynamicOperands, boolean producesValue, boolean stateInBytecode,
                SpecInfo[] specializations, ImplicitCastInfo[] implicitCasts,
                int aotPreparedWordOffsetIdx, int aotPreparedMask) {

    /**
     * Describes one specialization of a custom operation.
     *
     * @param methodName name of the specialization method
     * @param stateWordOffsetIdx state word of the SpecializationActive bit
     * @param activeMask mask of the SpecializationActive bit
     * @param hasCachedState whether the specialization has cached state other than binds
     * @param isFallback whether this is the {@code @Fallback} specialization
     * @param aotCapable whether the generated {@code prepareForAOT} activates the specialization
     * @param replacesMask specializations replaced by this one, as bits over the specialization
     *            indices
     * @param excludedByMask specializations that replace this one, as bits over the specialization
     *            indices
     */
    public record SpecInfo(String methodName, int stateWordOffsetIdx, int activeMask, boolean hasCachedState, boolean isFallback,
                    boolean aotCapable, long replacesMask, long excludedByMask) {
    }

    /**
     * Describes the implicit cast state of one operand: one bit per source type that was seen.
     *
     * @param operand index of the operand in the specialization signature
     * @param stateWordOffsetIdx state word holding the bits
     * @param shift position of the lowest bit
     * @param width number of bits, equal to {@code sourceTypes.length}
     * @param targetType the type the specialization expects, or {@code null} if not accessible
     * @param sourceTypes the source types in bit order; entries are {@code null} if not accessible
     */
    public record ImplicitCastInfo(int operand, int stateWordOffsetIdx, int shift, int width, Class<?> targetType, Class<?>[] sourceTypes) {
    }
}
