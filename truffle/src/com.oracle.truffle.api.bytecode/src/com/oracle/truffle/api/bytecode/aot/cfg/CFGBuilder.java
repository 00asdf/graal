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

import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

import com.oracle.truffle.api.bytecode.BytecodeNode;
import com.oracle.truffle.api.bytecode.aot.metadata.AOTMetaInfo;
import com.oracle.truffle.api.bytecode.aot.metadata.OpcodeInfo;
import com.oracle.truffle.api.bytecode.aot.metadata.OpcodeInfo.CFRole;
import com.oracle.truffle.api.bytecode.aot.metadata.OperationInfo;
import com.oracle.truffle.api.memory.ByteArraySupport;
import com.oracle.truffle.api.nodes.Node;

/**
 * Builds the {@link TruffleCFG} of one bytecode node in three linear passes:
 * <ol>
 * <li>{@link #decode} the instructions and mark the block leaders,</li>
 * <li>walk the instructions in bci order, {@link #buildBlocks} and compute stack
 * heights,</li>
 * <li>{@link #nestLoops} and calculate loop-data.</li>
 * </ol>
 * The second pass relies on the Bytecode DSL only branching backward via {@code branch.backward}:
 * every other edge goes forward, so all forward predecessors of a block are walked before it. A
 * block whose entry stack height is still unknown when the walk reaches it is therefore
 * unreachable and dropped, and predecessors are appended in ascending bci order with the back edge
 * last.
 */
public final class CFGBuilder {

    /** Same byte order as the generated interpreter's {@code BYTES} accessor. */
    private static final ByteArraySupport BYTES = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? ByteArraySupport.littleEndian() : ByteArraySupport.bigEndian();

    /*
     * Fixed offsets of an exception handler table entry. They mirror the
     * EXCEPTION_HANDLER_OFFSET_* constants of the generated root node class, which
     * BuilderElement.createDoCreateExceptionHandler emits in the DSL processor.
     */
    private static final int HANDLER_START_BCI = 0;
    private static final int HANDLER_END_BCI = 1;
    private static final int HANDLER_KIND = 2;
    private static final int HANDLER_BCI = 3;
    private static final int HANDLER_SP = 4;

    private final TruffleCFG cfg;
    private final byte[] bc;
    private final AOTMetaInfo meta;
    private final Node[] cachedNodes;
    private final int[] exceptHandlerTable;

    private boolean[] leader;
    /** Blocks by start bci, created on first reference; includes unreachable ones. */
    private Block[] blockAt;

    private CFGBuilder(BytecodeNode node, byte[] bc, Node[] cachedNodes, int[] exceptHandlerTable, AOTMetaInfo meta) {
        this.cfg = new TruffleCFG(node, bc, meta);
        this.bc = bc;
        this.meta = meta;
        this.cachedNodes = cachedNodes;
        this.exceptHandlerTable = exceptHandlerTable;
    }

    public static TruffleCFG build(BytecodeNode node, byte[] bc, Node[] cachedNodes, int[] exceptHandlerTable, AOTMetaInfo meta) {
        CFGBuilder builder = new CFGBuilder(node, bc, cachedNodes, exceptHandlerTable, meta);
        builder.decode();
        builder.buildBlocks();
        builder.nestLoops();

        // TODO build SSA

        return builder.cfg;
    }

    /*
     * Main passes
     */

    /**
     * Pass 1: decodes all instructions and marks a leader at bci 0, at every branch target, after
     * every instruction that does not simply fall through, and at every handler bound and entry.
     * Variadic stack effects are resolved from their count immediate.
     */
    private void decode() {
        readExceptHandlers();
        cfg.instructionByBci = new Instruction[bc.length];
        leader = new boolean[bc.length + 1];
        // Leaders at the entry, the end and every handler bound and entry
        leader[0] = true;
        // Sentinel: the last block ends at a leader too, even if the bytecode falls off the end.
        leader[bc.length] = true;
        for (ExceptHandler h : cfg.exceptHandlers) {
            leader[h.startBci] = true;
            leader[h.handlerBci] = true;
            leader[h.endBci] = true;
        }

        int bci = 0;
        while (bci < bc.length) {
            // Decode the instruction
            int opcode = BYTES.getShort(bc, bci);
            OpcodeInfo info = meta.opcode(opcode);
            int pops = info.pops();
            int pushes = info.pushes();
            switch (info.stackEffect()) {
                case LOAD_VARIADIC -> {
                    // [op, offset:int, count:short]
                    pops = BYTES.getShort(bc, bci + info.countImm());
                    pushes = 0;
                }
                case CREATE_VARIADIC -> {
                    // [op, count:int]
                    pops = Math.min(BYTES.getInt(bc, bci + info.countImm()), meta.variadicStackLimit());
                    pushes = 1;
                }
            }
            int target = info.branchTargetImm() >= 0 ? BYTES.getInt(bc, bci + info.branchTargetImm()) : -1;
            int local = info.localImm() >= 0 ? BYTES.getShort(bc, bci + info.localImm()) : -1;
            OperationInfo operation = meta.operationOf(info);
            boolean mayThrow = operation != null || info.role() == CFRole.THROW || info.role() == CFRole.INSTRUMENTATION;
            Node cachedNode = info.nodeImm() >= 0 ? cachedNodes[BYTES.getInt(bc, bci + info.nodeImm())] : null;
            Instruction instruction = new Instruction(bci, opcode, info, pops, pushes, target, local, mayThrow, operation, cachedNode);

            // Record the instruction and mark the leaders its control flow creates
            cfg.instructionByBci[bci] = instruction;
            cfg.frameSlotCount = Math.max(cfg.frameSlotCount, local + 1);
            switch (info.role()) {
                case INVALIDATE, UNSUPPORTED:
                    throw error(bci, "unsupported instruction " + info.name());
                case YIELD, CUSTOM_YIELD:
                    // Resume points would be additional entries (one CFG view per entry).
                    // TODO: BCAOT cfg; hook for continuations
                    throw error(bci, "continuations are not supported yet: " + info.name());
                case BRANCH, BRANCH_BACKWARD, BRANCH_FALSE, SHORT_CIRCUIT:
                    leader[target] = true;
                    leader[instruction.nextBci()] = true;
                    break;
                case RETURN, CUSTOM_RETURN, THROW:
                    leader[instruction.nextBci()] = true;
                    break;
                default:
                    break;
            }
            bci = instruction.nextBci();
        }

        // Check that the instructions tile the bytecode and every leader starts one
        if (bci != bc.length) {
            throw error(bci, "last instruction ends after the bytecode array (length " + bc.length + ")");
        }
        for (int i = 0; i < bc.length; i++) {
            if (leader[i] && cfg.instructionByBci[i] == null) {
                throw error(i, "branch or handler target is not an instruction");
            }
        }
    }

    /**
     * Pass 2: starts a block at every leader and connects it when it ends. Instructions of
     * unreachable blocks are skipped and keep {@code block == null}.
     */
    private void buildBlocks() {
        blockAt = new Block[bc.length];
        cfg.blocks = new ArrayList<>();
        cfg.loops = new ArrayList<>();
        connect(cfg.entry, blockStartingAt(0), Edge.Kind.ENTRY, null, 0);
        Block current = null;
        for (int bci = 0; bci < bc.length;) {
            Instruction instruction = cfg.instructionByBci[bci];
            if (leader[bci]) {
                current = enterBlock(bci);
            }
            bci = instruction.nextBci();
            if (current != null) {
                append(current, instruction);
                if (leader[bci]) {
                    connectSuccessors(current, instruction);
                }
            }
        }
    }

    /**
     * Pass 3: nests the loops by interval containment and assigns each block its innermost loop
     * and each loop its exits.
     */
    private void nestLoops() {
        List<Loop> loops = cfg.loops;
        loops.sort(Comparator.comparingInt((Loop l) -> l.startBci).thenComparingInt(l -> -l.endBci));
        Deque<Loop> open = new ArrayDeque<>();
        int nextLoop = 0;
        for (Block b : cfg.blocks) {
            while (!open.isEmpty() && !open.peek().contains(b.startBci)) {
                open.pop();
            }
            for (; nextLoop < loops.size() && loops.get(nextLoop).startBci == b.startBci; nextLoop++) {
                Loop loop = loops.get(nextLoop);
                if (!open.isEmpty()) {
                    loop.parent = open.peek();
                    loop.parent.children.add(loop);
                }
                loop.depth = loop.parent == null ? 1 : loop.parent.depth + 1;
                open.push(loop);
            }
            b.innermostLoop = open.peek();
            for (Loop loop = b.innermostLoop; loop != null; loop = loop.parent) {
                for (Edge e : b.succs) {
                    if (e.to != cfg.exit && !loop.contains(e.to.startBci)) {
                        loop.exits.add(e);
                    }
                }
            }
        }
    }

    /*
     * Helpers
     */

    private void readExceptHandlers() {
        List<ExceptHandler> exceptHandlers = new ArrayList<>();
        int stride = meta.handlerStride();
        for (int i = 0; i + stride <= exceptHandlerTable.length; i += stride) {
            int kind = exceptHandlerTable[i + HANDLER_KIND];
            if (kind != meta.handlerKindCustom()) {
                // No tag handlers: prepareForAOT skips roots with materialized tags.
                // TODO: BCAOT cfg; epilog handlers
                throw error(exceptHandlerTable[i + HANDLER_START_BCI], "unsupported handler kind " + kind);
            }
            exceptHandlers.add(new ExceptHandler(i / stride, exceptHandlerTable[i + HANDLER_START_BCI], exceptHandlerTable[i + HANDLER_END_BCI], kind,
                            exceptHandlerTable[i + HANDLER_BCI], exceptHandlerTable[i + HANDLER_SP]));
        }
        cfg.exceptHandlers = exceptHandlers;
    }

    /**
     * Returns the block starting at the bci and numbers it, or {@code null} if it is unreachable,
     * i.e. no edge has set its entry stack height before the walk reaches it.
     */
    private Block enterBlock(int bci) {
        Block b = blockStartingAt(bci);
        if (b.spAtEntry < 0) {
            return null;
        }
        b.id = cfg.blocks.size();
        cfg.blocks.add(b);
        return b;
    }

    private void append(Block b, Instruction instruction) {
        int sp = b.instructions.isEmpty() ? b.spAtEntry : b.lastInstruction().spAfter();
        instruction.spBefore = sp;
        instruction.block = b;
        b.instructions.add(instruction);
        cfg.maxStackHeight = Math.max(cfg.maxStackHeight, Math.max(sp, instruction.spAfter()));
        if (instruction.mayThrow) {
            connectToHandler(b, instruction);
        }
    }

    private Block blockStartingAt(int bci) {
        Block b = blockAt[bci];
        if (b == null) {
            int end = cfg.instructionByBci[bci].nextBci();
            while (!leader[end]) {
                end = cfg.instructionByBci[end].nextBci();
            }
            b = new Block(TruffleCFG.UNNUMBERED_ID, bci, end);
            blockAt[bci] = b;
        }
        return b;
    }

    /**
     * Adds the successor edges of a block from the control-flow role of its last instruction.
     */
    private void connectSuccessors(Block b, Instruction last) {
        int sp = last.spAfter();
        switch (last.info.role()) {
            case BRANCH:
                connect(b, blockStartingAt(last.branchTarget), Edge.Kind.JUMP, last, sp);
                break;
            case BRANCH_BACKWARD:
                connect(b, blockStartingAt(last.branchTarget), Edge.Kind.BACK, last, sp);
                break;
            case BRANCH_FALSE:
                connect(b, blockStartingAt(last.nextBci()), Edge.Kind.TRUE, last, sp);
                connect(b, blockStartingAt(last.branchTarget), Edge.Kind.FALSE, last, sp);
                break;
            case SHORT_CIRCUIT:
                connect(b, blockStartingAt(last.branchTarget), Edge.Kind.SC_TAKEN, last, last.spBefore - last.info.takenPops());
                connect(b, blockStartingAt(last.nextBci()), Edge.Kind.FALLTHROUGH, last, sp);
                break;
            case RETURN, CUSTOM_RETURN:
                connect(b, cfg.exit, Edge.Kind.EXIT, last, sp);
                break;
            case THROW:
                // The edge to a catching handler was added by connectToHandler.
                if (findHandler(last.bci) == null) {
                    connect(b, cfg.exit, Edge.Kind.EXIT, last, sp);
                }
                break;
            default:
                // TODO: BCAOT cfg; noreturn custom ops (fall-through is conservative)
                connect(b, blockStartingAt(last.nextBci()), Edge.Kind.FALLTHROUGH, last, sp);
                break;
        }
    }

    /**
     * Adds the factored exception edge of a block (Choi et al. 1999) at its first throwing
     * instruction. The first covering handler in table order catches, as in the interpreter's
     * handler lookup.
     */
    private void connectToHandler(Block b, Instruction instruction) {
        ExceptHandler h = findHandler(instruction.bci);
        if (h != null && b.catchingHandler == null) {
            b.catchingHandler = h;
            h.handlerBlock = blockStartingAt(h.handlerBci);
            connect(b, h.handlerBlock, Edge.Kind.EXCEPTION, instruction, h.handlerSp);
        }
    }

    private ExceptHandler findHandler(int bci) {
        for (ExceptHandler h : cfg.exceptHandlers) {
            if (h.covers(bci)) {
                return h;
            }
        }
        return null;
    }

    /**
     * Adds an edge and propagates the stack height to its target. A back edge creates the loop of
     * its target.
     */
    private void connect(Block from, Block to, Edge.Kind kind, Instruction origin, int spAtTarget) {
        Edge e = new Edge(from, to, kind, origin);
        e.spAtTarget = spAtTarget;
        from.succs.add(e);
        e.predIndex = to.preds.size();
        to.preds.add(e);
        if (to == cfg.exit) {
            return;
        }
        if (kind == Edge.Kind.BACK) {
            if (to.spAtEntry < 0) {
                throw error(to.startBci, to + " is only reachable by a backward edge");
            } else if (to.loopHeader) {
                throw error(to.startBci, "loop header with several back edges");
            }
            to.loopHeader = true;
            cfg.loops.add(new Loop(to, from));
        }
        if (to.spAtEntry < 0) {
            to.spAtEntry = spAtTarget;
        }
    }

    private IllegalStateException error(int bci, String message) {
        return new IllegalStateException(String.format("%s at bci %04x: %s", CFGDumper.rootName(cfg), bci, message));
    }
}
