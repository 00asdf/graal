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
 * Interpreter-level metadata for the bytecode AOT analysis. The annotation processor generates one
 * constant instance per interpreter, as {@code AOTMetaHolder.META} in the generated root node
 * class.
 *
 * @param opcodes opcode descriptions indexed by opcode value; unused values are {@code null}
 * @param operations custom operations, indexed by {@link OpcodeInfo#operationIdx()}
 * @param handlerStride number of ints per entry in the exception handler table
 * @param handlerKindCustom handler kind of a regular (try-catch) exception handler
 * @param variadicStackLimit maximum number of values {@code create.variadic} pops, or -1
 */
public record AOTMetaInfo(OpcodeInfo[] opcodes, OperationInfo[] operations, int handlerStride, int handlerKindCustom, int variadicStackLimit) {

    public OpcodeInfo opcode(int opcode) {
        OpcodeInfo info = opcode >= 0 && opcode < opcodes.length ? opcodes[opcode] : null;
        if (info == null) {
            throw new IllegalArgumentException("Unknown opcode " + opcode);
        }
        return info;
    }

    /**
     * Returns {@code null} for builtin opcodes.
     */
    public OperationInfo operationOf(OpcodeInfo info) {
        return info.operationIdx() < 0 ? null : operations[info.operationIdx()];
    }
}
