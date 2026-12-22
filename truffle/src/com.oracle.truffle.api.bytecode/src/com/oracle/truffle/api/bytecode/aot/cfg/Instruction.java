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

package com.oracle.truffle.api.bytecode.aot.cfg;

import com.oracle.truffle.api.bytecode.aot.metadata.OpcodeInfo;
import com.oracle.truffle.api.bytecode.aot.metadata.OpcodeInfo.LocalAccess;
import com.oracle.truffle.api.bytecode.aot.metadata.OperationInfo;
import com.oracle.truffle.api.nodes.Node;

/**
 * One decoded instruction. Stack slots are numbered from the bottom of the operand stack, so an
 * instruction uses the slots {@code [spBefore - pops, spBefore)} and defines the slots
 * {@code [spBefore - pops, spBefore - pops + pushes)}. Unlike {@link OpcodeInfo#pops()} and
 * {@link OpcodeInfo#pushes()}, {@link #pops} and {@link #pushes} are the actual counts of this
 * instruction, with variadic counts resolved from its count immediate.
 * <p>
 * {@link #operation} and {@link #cachedNode} are {@code null} for builtin instructions;
 * {@link #cachedNode} is also {@code null} for custom instructions with singleton nodes.
 */
public final class Instruction {

    public final int bci;
    public final int opcode;
    public final OpcodeInfo info;
    public final int pops;
    public final int pushes;
    public final int branchTarget;
    public final int localIndex;
    public final boolean mayThrow;
    public final OperationInfo operation;
    public final Node cachedNode;

    int spBefore = -1;
    Block block;

    Instruction(int bci, int opcode, OpcodeInfo info, int pops, int pushes, int branchTarget, int localIndex, boolean mayThrow, OperationInfo operation, Node cachedNode) {
        this.bci = bci;
        this.opcode = opcode;
        this.info = info;
        this.pops = pops;
        this.pushes = pushes;
        this.branchTarget = branchTarget;
        this.localIndex = localIndex;
        this.mayThrow = mayThrow;
        this.operation = operation;
        this.cachedNode = cachedNode;
    }

    public int nextBci() {
        return bci + info.length();
    }

    public int spBefore() {
        return spBefore;
    }

    public int spAfter() {
        return spBefore - pops + pushes;
    }

    public int firstStackSlot() {
        return spBefore - pops;
    }

    public LocalAccess localAccess() {
        return info.localAccess();
    }

    public Block block() {
        return block;
    }

    @Override
    public String toString() {
        return String.format("%04x %s", bci, info.name());
    }
}
