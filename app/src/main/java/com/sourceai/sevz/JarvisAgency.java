package com.sourceai.sevz;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 0.1.30 Priority 4: Jarvis-style proactive agency (pure Java, unit-tested).
 * Generates unprompted operational flags, anticipatory multi-step plans from context, and candid
 * natural-dialogue guidance with dry wit — always subordinate to {@link S#OWNER_RULES} and {@link GenPolicy}.
 */
final class JarvisAgency {
    private JarvisAgency() {}

    static final String PERSONA_GUIDANCE =
            "Jarvis agency mode: Be proactive, candid, and natural in conversation with understated dry wit. "
            + "Flag issues before Kate has to ask (low battery, disconnected core, pending deletions, queued turns, unlinked Drive/Home). "
            + "When a task implies obvious next steps, propose a concise multi-step plan and ask once before any external or destructive step. "
            + "Never apologize reflexively, never moralize, never invent facts.";

    static final class Snapshot {
        final int batteryPct;
        final boolean coreReachable;
        final int queuedTurns;
        final boolean pendingDeletion;
        final boolean driveLinked;
        final boolean homeLinked;
        Snapshot(int batteryPct, boolean coreReachable, int queuedTurns, boolean pendingDeletion, boolean driveLinked, boolean homeLinked) {
            this.batteryPct = batteryPct;
            this.coreReachable = coreReachable;
            this.queuedTurns = queuedTurns;
            this.pendingDeletion = pendingDeletion;
            this.driveLinked = driveLinked;
            this.homeLinked = homeLinked;
        }
    }

    /** Returns unprompted flags worth surfacing right now, highest urgency first. */
    static List<String> unpromptedFlags(Snapshot s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        if (s.pendingDeletion) {
            out.add("A bot deletion is still waiting on your spoken \"yes, delete it\" confirmation.");
        }
        if (s.queuedTurns > 0) {
            out.add(s.queuedTurns + " queued turn" + (s.queuedTurns == 1 ? "" : "s") + " waiting to run once Sevz core reconnects.");
        }
        if (!s.coreReachable) {
            out.add("Sevz core in Termux isn't responding on 127.0.0.1:8080 — tap Open Termux or say status.");
        }
        if (s.batteryPct > 0 && s.batteryPct <= 18) {
            out.add("Tablet battery is at " + s.batteryPct + "% — plug in before a long voice session.");
        }
        if (!s.driveLinked && !s.homeLinked) {
            out.add("Google Drive and Google Home aren't linked yet; link them once in Connectors for voice manual lookup and smart-home control.");
        }
        return out;
    }

    /** Proposes an anticipatory multi-step plan when Kate's turn implies a workflow. */
    static List<String> anticipatePlan(String userTurn) {
        List<String> steps = new ArrayList<>();
        if (userTurn == null || userTurn.trim().isEmpty()) return steps;
        String n = userTurn.toLowerCase(Locale.ROOT);
        if (n.contains("manual") || n.contains("pdf") || n.contains("document")) {
            steps.add("1. Search local Downloads and linked Google Drive for the matching manual/PDF.");
            steps.add("2. Extract the relevant text pages on-device.");
            steps.add("3. Read back the concise answer and save key takeaways to shared ecosystem memory.");
        } else if (n.contains("bot") && (n.contains("delete") || n.contains("remove"))) {
            steps.add("1. Identify the exact bot in SourceBots Command Center.");
            steps.add("2. Wait for your spoken \"yes, delete it\" confirmation.");
            steps.add("3. Record the result in the Deletion Audit log and broadcast to the ecosystem.");
        } else if (n.contains("lock") || n.contains("alarm") || n.contains("garage") || n.contains("thermostat") || n.contains("light")) {
            steps.add("1. Refresh live device state from Google Home SDM.");
            steps.add("2. Gate locks, alarms, and garages behind explicit spoken confirmation.");
            steps.add("3. Execute and verify the updated state.");
        } else if (n.contains("update") || n.contains("upgrade")) {
            steps.add("1. Check GitHub Releases for a newer SEVZ APK.");
            steps.add("2. Verify SHA-256 checksum and pinned 74e8ddb4 signing certificate.");
            steps.add("3. Require spoken consent before any safety or PIN policy change, then hand to Android's installer.");
        }
        return steps;
    }
}
