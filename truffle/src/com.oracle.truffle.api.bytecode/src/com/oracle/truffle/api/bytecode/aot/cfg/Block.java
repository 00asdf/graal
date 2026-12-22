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

import java.util.ArrayList;
import java.util.List;

/**
 * A basic block covering the bci range {@code [startBci, endBci)}. The id of a real block is its
 * index in {@link TruffleCFG#blocks()}. The virtual entry and exit blocks have no instructions,
 * negative ids and bcis of -1.
 * <p>
 * The predecessors are ordered forward predecessors by ascending bci first and the back edge last,
 * so {@link Edge#predIndex()} is the phi operand index. {@link #innermostLoop()} is {@code null}
 * outside of loops.
 * <p>
 * Handler ranges start and end at block boundaries, so all instructions of a block are caught by
 * the same handler: {@link #catchingHandler()}, or {@code null} if no handler covers the block.
 */
public final class Block {

    public final int startBci;
    public final int endBci;

    final List<Instruction> instructions = new ArrayList<>();
    final List<Edge> preds = new ArrayList<>();
    final List<Edge> succs = new ArrayList<>();

    int id;
    int spAtEntry = -1;
    ExceptHandler catchingHandler;
    Loop innermostLoop;
    boolean loopHeader;

    Block(int id, int startBci, int endBci) {
        this.id = id;
        this.startBci = startBci;
        this.endBci = endBci;
    }

    public int id() {
        return id;
    }

    public List<Instruction> instructions() {
        return instructions;
    }

    public Instruction lastInstruction() {
        return instructions.get(instructions.size() - 1);
    }

    public List<Edge> preds() {
        return preds;
    }

    public List<Edge> succs() {
        return succs;
    }

    public ExceptHandler catchingHandler() {
        return catchingHandler;
    }

    /**
     * Returns the stack height at block entry, which is the same on every incoming edge.
     */
    public int spAtEntry() {
        return spAtEntry;
    }

    public Loop innermostLoop() {
        return innermostLoop;
    }

    public boolean isLoopHeader() {
        return loopHeader;
    }

    /**
     * Returns whether SSA construction needs phis here: two or more predecessors, or a loop
     * header.
     */
    public boolean isJoin() {
        return preds.size() >= 2 || loopHeader;
    }

    @Override
    public String toString() {
        return switch (id) {
            case TruffleCFG.ENTRY_ID -> "Entry";
            case TruffleCFG.EXIT_ID -> "Exit";
            case TruffleCFG.UNNUMBERED_ID -> String.format("B@%04x", startBci);
            default -> "B" + id;
        };
    }
}
