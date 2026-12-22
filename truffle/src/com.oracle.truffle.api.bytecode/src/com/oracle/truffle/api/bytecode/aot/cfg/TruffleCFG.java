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

import java.util.List;

import com.oracle.truffle.api.bytecode.BytecodeNode;
import com.oracle.truffle.api.bytecode.aot.metadata.AOTMetaInfo;

/**
 * Control-flow graph of one bytecode node, built from its bytecode {@link #bc}. It contains only
 * reachable blocks. Blocks are in bci order, which is a topological order of the forward edges.
 * Loops are ordered by start bci, so outer loops come before inner ones.
 * <p>
 * The only successor of the virtual {@link #entry()} block is the block at bci 0. The predecessors
 * of the virtual {@link #exit()} block are the returning and throwing blocks.
 */
public final class TruffleCFG {

    static final int ENTRY_ID = -1;
    static final int EXIT_ID = -2;
    static final int UNNUMBERED_ID = -3;

    public final BytecodeNode node;
    public final byte[] bc;
    public final AOTMetaInfo meta;

    final Block entry = new Block(ENTRY_ID, -1, -1);
    final Block exit = new Block(EXIT_ID, -1, -1);
    List<Block> blocks;
    List<Loop> loops;
    List<ExceptHandler> exceptHandlers;
    Instruction[] instructionByBci;
    int maxStackHeight;
    int frameSlotCount;

    TruffleCFG(BytecodeNode node, byte[] bc, AOTMetaInfo meta) {
        this.node = node;
        this.bc = bc;
        this.meta = meta;
    }

    public List<Block> blocks() {
        return blocks;
    }

    public Block entry() {
        return entry;
    }

    public Block exit() {
        return exit;
    }

    public List<Loop> loops() {
        return loops;
    }

    public List<ExceptHandler> exceptHandlers() {
        return exceptHandlers;
    }

    /**
     * Returns the instruction at the bci, or {@code null} if no reachable instruction starts there.
     */
    public Instruction instructionAt(int bci) {
        Instruction instruction = instructionByBci[bci];
        return instruction != null && instruction.block != null ? instruction : null;
    }

    public int maxStackHeight() {
        return maxStackHeight;
    }

    /**
     * Returns one more than the highest frame index accessed by a local instruction.
     */
    public int frameSlotCount() {
        return frameSlotCount;
    }
}
