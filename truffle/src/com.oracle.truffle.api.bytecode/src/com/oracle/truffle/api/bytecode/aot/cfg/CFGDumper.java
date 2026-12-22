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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.oracle.truffle.api.nodes.RootNode;

/**
 * Writes a {@link TruffleCFG} as a Graphviz DOT file.
 */
public final class CFGDumper {

    private CFGDumper() {
    }

    /**
     * Writes {@code <root>-<id>.dot} into the directory and returns its path.
     */
    public static Path dump(TruffleCFG cfg, Path dir) throws IOException {
        Files.createDirectories(dir);
        String base = rootName(cfg).replaceAll("[^A-Za-z0-9_.-]", "_") + "-" + Integer.toHexString(System.identityHashCode(cfg.node));
        Path dot = dir.resolve(base + ".dot");
        Files.writeString(dot, toDOT(cfg));
        return dot;
    }

    public static String rootName(TruffleCFG cfg) {
        RootNode root = cfg.node.getRootNode();
        String name = root == null ? null : root.getName();
        return name == null || name.isEmpty() ? "root" : name;
    }

    /**
     * Renders the CFG in DOT format. Loops are clusters, back edges are dashed and exception edges
     * dotted.
     */
    public static String toDOT(TruffleCFG cfg) {
        StringBuilder sb = new StringBuilder();
        sb.append("digraph \"").append(escape(rootName(cfg))).append("\" {\n");
        sb.append("  node [shape=box, fontname=\"monospace\", fontsize=10];\n");
        sb.append("  edge [fontname=\"monospace\", fontsize=9];\n");
        StringBuilder graphLabel = new StringBuilder(rootName(cfg)).append(String.format(": maxStack=%d, frameSlots=%d\\l", cfg.maxStackHeight, cfg.frameSlotCount));
        for (ExceptHandler h : cfg.exceptHandlers) {
            graphLabel.append(h).append(h.handlerBlock == null ? " (unreachable)" : " -> " + h.handlerBlock).append("\\l");
        }
        sb.append("  labelloc=t; label=\"").append(escape(graphLabel.toString())).append("\";\n");
        sb.append("  Entry [shape=oval]; Exit [shape=oval];\n");
        for (Block b : cfg.blocks) {
            if (b.innermostLoop == null) {
                appendBlock(sb, b, "  ");
            }
        }
        for (Loop loop : cfg.loops) {
            if (loop.parent == null) {
                appendLoop(sb, cfg, loop, "  ");
            }
        }
        appendEdges(sb, cfg.entry);
        for (Block b : cfg.blocks) {
            appendEdges(sb, b);
        }
        sb.append("}\n");
        return sb.toString();
    }

    private static void appendLoop(StringBuilder sb, TruffleCFG cfg, Loop loop, String indent) {
        sb.append(indent).append("subgraph cluster_").append(Integer.toHexString(loop.startBci)).append(" {\n");
        sb.append(indent).append("  style=rounded; label=\"").append(loop).append(", ").append(loop.exits.size()).append(" exits\";\n");
        for (Block b : cfg.blocks) {
            if (b.innermostLoop == loop) {
                appendBlock(sb, b, indent + "  ");
            }
        }
        for (Loop child : loop.children) {
            appendLoop(sb, cfg, child, indent + "  ");
        }
        sb.append(indent).append("}\n");
    }

    private static void appendBlock(StringBuilder sb, Block b, String indent) {
        StringBuilder label = new StringBuilder();
        label.append(String.format("%s [%04x,%04x) sp=%d%s%s\\l", b, b.startBci, b.endBci, b.spAtEntry,
                        b.loopHeader ? " header" : "", b.isJoin() ? " join" : ""));
        for (Instruction instruction : b.instructions) {
            label.append(escape(formatInstruction(instruction))).append("\\l");
        }
        sb.append(indent).append(b).append(" [label=\"").append(label).append("\"];\n");
    }

    private static void appendEdges(StringBuilder sb, Block b) {
        for (Edge e : b.succs) {
            String style = switch (e.kind) {
                case BACK -> ", style=dashed";
                case EXCEPTION -> ", style=dotted";
                default -> "";
            };
            sb.append(String.format("  %s -> %s [label=\"%s #%d sp=%d\"%s];%n", e.from, e.to, e.kind, e.predIndex, e.spAtTarget, style));
        }
    }

    /**
     * Formats one instruction with its stack height and immediates.
     */
    public static String formatInstruction(Instruction instruction) {
        StringBuilder sb = new StringBuilder(String.format("%04x sp=%-2d %s", instruction.bci, instruction.spBefore, instruction.info.name()));
        if (instruction.branchTarget >= 0) {
            sb.append(String.format(" -> %04x", instruction.branchTarget));
        }
        if (instruction.localIndex >= 0) {
            sb.append(" #").append(instruction.localIndex).append(' ').append(instruction.localAccess());
        }
        return sb.toString();
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\\\\l", "\\l");
    }
}
