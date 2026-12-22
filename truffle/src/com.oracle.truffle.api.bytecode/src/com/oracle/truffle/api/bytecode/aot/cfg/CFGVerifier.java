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

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import com.oracle.truffle.api.bytecode.aot.metadata.OpcodeInfo.CFRole;
import com.oracle.truffle.api.bytecode.aot.metadata.OperationInfo;
import com.oracle.truffle.api.bytecode.aot.metadata.OperationInfo.SpecInfo;
import com.oracle.truffle.api.dsl.Specialization;

/**
 * Checks the invariants of a {@link TruffleCFG}. Since the CFG is derived from the generated
 * metadata, a failure points to a bug in either the builder or the metadata.
 */
public final class CFGVerifier {

    private final TruffleCFG cfg;
    private final List<String> errors = new ArrayList<>();

    private CFGVerifier(TruffleCFG cfg) {
        this.cfg = cfg;
    }

    /**
     * Verifies the CFG and throws an {@link IllegalStateException} listing all violations.
     */
    public static void verify(TruffleCFG cfg) {
        CFGVerifier v = new CFGVerifier(cfg);
        v.verifyBlocks();
        v.verifyExceptHandlers();
        v.verifyLoops();
        v.verifyOperations();
        if (!v.errors.isEmpty()) {
            throw new IllegalStateException("CFG verification failed for " + CFGDumper.rootName(cfg) + ":\n  " + String.join("\n  ", v.errors));
        }
    }

    private void verifyBlocks() {
        int previousStart = -1;
        for (Block b : cfg.blocks) {
            check(b.startBci > previousStart, b, "blocks not in bci order");
            previousStart = b.startBci;
            int bci = b.startBci;
            for (Instruction instruction : b.instructions) {
                check(instruction.bci == bci, b, "instructions not contiguous at " + hex(instruction.bci));
                check(instruction.spBefore >= instruction.pops && instruction.spBefore <= cfg.maxStackHeight, b, "bad stack height at " + hex(instruction.bci));
                if (instruction.info.role() == CFRole.RETURN) {
                    check(instruction.spBefore == instruction.pops, b, "return at " + hex(instruction.bci) + " sees sp " + instruction.spBefore);
                }
                bci = instruction.nextBci();
            }
            check(bci == b.endBci, b, "last instruction does not end at the block end");
            for (Edge e : b.preds) {
                check(e.to == b && b.preds.get(e.predIndex) == e, b, "bad predecessor index of " + e);
                check(e.spAtTarget == b.spAtEntry, b, "stack height " + e.spAtTarget + " on " + e + ", block entry " + b.spAtEntry);
                check(e.from == cfg.entry || e.from.succs.contains(e), b, "predecessor edge missing in successors: " + e);
            }
            for (int i = 0; i < b.preds.size(); i++) {
                boolean back = b.preds.get(i).kind == Edge.Kind.BACK;
                check(!back || i == b.preds.size() - 1, b, "back edge is not the last predecessor");
            }
            for (Edge e : b.succs) {
                check(e.to == cfg.exit || (e.kind == Edge.Kind.BACK) == (e.to.startBci <= b.startBci), b, "edge direction does not match its kind: " + e);
            }
        }
    }

    private void verifyExceptHandlers() {
        for (Block b : cfg.blocks) {
            for (Instruction instruction : b.instructions) {
                if (instruction.mayThrow) {
                    ExceptHandler h = firstCoveringHandler(instruction.bci);
                    check(h == b.catchingHandler, b, hex(instruction.bci) + " is caught by " + h + ", block by " + b.catchingHandler);
                }
            }
        }
        for (ExceptHandler h : cfg.exceptHandlers) {
            if (h.handlerBlock != null) {
                check(h.handlerBlock.spAtEntry == h.handlerSp, h.handlerBlock, "handler " + h + " entered with sp " + h.handlerBlock.spAtEntry);
                check(h.handlerBci >= h.endBci, h.handlerBlock, "handler " + h + " precedes its protected range");
            }
        }
    }

    private ExceptHandler firstCoveringHandler(int bci) {
        for (ExceptHandler h : cfg.exceptHandlers) {
            if (h.covers(bci)) {
                return h;
            }
        }
        return null;
    }

    private void verifyLoops() {
        for (Loop loop : cfg.loops) {
            check(loop.header.startBci == loop.startBci, loop.header, loop + " header is not the interval start");
            Edge back = loop.header.preds.get(loop.header.preds.size() - 1);
            check(back.kind == Edge.Kind.BACK && back.from == loop.loopEnd, loop.header, loop + " back edge mismatch");
            check(loop.parent == null || loop.endBci <= loop.parent.endBci, loop.header, loop + " overlaps " + loop.parent);
            for (Edge e : loop.header.preds) {
                if (e.kind != Edge.Kind.BACK) {
                    check(e.from == cfg.entry || !loop.contains(e.from.startBci), loop.header, loop + " entered from inside by " + e);
                }
            }
        }
        for (Block b : cfg.blocks) {
            for (Loop loop = b.innermostLoop; loop != null; loop = loop.parent) {
                if (b != loop.header) {
                    for (Edge e : b.preds) {
                        check(e.from != cfg.entry && loop.contains(e.from.startBci), b, "irreducible: " + e + " enters " + loop + " below its header");
                    }
                }
            }
        }
    }

    private void verifyOperations() {
        for (Block b : cfg.blocks) {
            for (Instruction instruction : b.instructions) {
                if (instruction.operation != null) {
                    verifyOperation(b, instruction, instruction.operation);
                }
            }
        }
    }

    private void verifyOperation(Block b, Instruction instruction, OperationInfo op) {
        check(!op.stateInBytecode() || maxStateWordOffsetIdx(op) < instruction.info.stateImms().length, b, instruction + ": state word offset index out of range");
        if (op.operationClass() != null) {
            for (SpecInfo spec : op.specializations()) {
                Method m = findSpecializationMethod(op.operationClass(), spec);
                check(m != null, b, instruction + ": no specialization method " + spec.methodName());
                if (m != null) {
                    check(m.getParameterCount() >= op.dynamicOperands(), b, instruction + ": " + spec.methodName() + " has fewer parameters than operands");
                }
            }
        }
    }

    private static int maxStateWordOffsetIdx(OperationInfo op) {
        int max = op.aotPreparedWordOffsetIdx();
        for (SpecInfo spec : op.specializations()) {
            max = Math.max(max, spec.stateWordOffsetIdx());
        }
        for (var cast : op.implicitCasts()) {
            max = Math.max(max, cast.stateWordOffsetIdx());
        }
        return max;
    }

    private static Method findSpecializationMethod(Class<?> operationClass, SpecInfo spec) {
        for (Class<?> c = operationClass; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                // @Fallback has CLASS retention, so fallbacks are matched by name only.
                if (m.getName().equals(spec.methodName()) && (spec.isFallback() || m.isAnnotationPresent(Specialization.class))) {
                    return m;
                }
            }
        }
        return null;
    }

    private void check(boolean condition, Block b, String message) {
        if (!condition) {
            errors.add(b + ": " + message);
        }
    }

    private static String hex(int bci) {
        return String.format("%04x", bci);
    }
}
