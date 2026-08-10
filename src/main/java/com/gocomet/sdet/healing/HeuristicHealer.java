package com.gocomet.sdet.healing;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Tier 2 of the healing pipeline: find the lost element by structural similarity, no model needed.
 *
 * <p>This tier exists for three reasons. It is free, it is instant, and it means the whole
 * framework still works on a laptop with no API key and no network. The LLM tier only gets
 * consulted when this one is genuinely unsure — which is the right economics for something
 * that runs on every commit.
 *
 * <p>Weighting reflects what actually survives a frontend refactor. Visible text and ARIA
 * labels are written for humans and rarely change; class names are churned by design systems
 * and ids by component renames. So text and attributes are weighted above class and id.
 */
public final class HeuristicHealer {

    /** A candidate element and how closely it matches the lost one, 0..1. */
    public record Scored(ElementDescriptor candidate, double score, String rationale) {
    }

    private HeuristicHealer() {
    }

    public static Optional<Scored> best(ElementDescriptor target, List<ElementDescriptor> candidates) {
        return candidates.stream()
                .filter(ElementDescriptor::visible)
                .map(c -> score(target, c))
                .max(Comparator.comparingDouble(Scored::score));
    }

    /** Ranked shortlist handed to the LLM tier when the heuristic alone is not confident enough. */
    public static List<Scored> shortlist(ElementDescriptor target, List<ElementDescriptor> candidates, int limit) {
        return candidates.stream()
                .filter(ElementDescriptor::visible)
                .map(c -> score(target, c))
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .limit(limit)
                .toList();
    }

    /**
     * Identity is decided by <em>stable</em> evidence only; class and id are tie-breakers.
     *
     * <p>This split is the important design decision in the whole tier, and the first
     * version got it wrong. Averaging class and id in alongside the semantic signals let
     * them veto a correct match: an input whose aria-label, placeholder and type were all
     * exact matches still scored below threshold purely because its class and id had been
     * renamed. But a frontend refactor is <em>defined</em> as renaming class and id — using
     * them as primary evidence means the healer fails in precisely the case it exists for.
     *
     * <p>So the stable signals (visible text, human-authored attributes, surrounding text)
     * carry the score on their own up to {@code 0.90}, and agreement on class/id can add
     * the last {@code 0.10}. A perfect semantic match with a totally renamed class and id
     * still clears the threshold; a class match alone can never carry a wrong element over it.
     */
    static Scored score(ElementDescriptor target, ElementDescriptor candidate) {
        // Tag is a gate, not a weighted term. A button is never a table row, and no amount
        // of textual similarity should be able to argue otherwise.
        if (!target.tag().equals(candidate.tag())) {
            return new Scored(candidate, 0.0,
                    "tag mismatch (" + target.tag() + " vs " + candidate.tag() + ")");
        }

        StringBuilder why = new StringBuilder("tag=").append(candidate.tag());
        double core = 0.0;
        double weight = 0.0;

        // Visible text — written for humans, so it survives design-system churn.
        if (!target.text().isBlank() || !candidate.text().isBlank()) {
            double s = Similarity.strings(target.text(), candidate.text());
            core += s * 0.40;
            weight += 0.40;
            why.append(String.format(", text=%.2f", s));
        }

        // Human-authored attributes: aria-label, placeholder, name, type, data-* hooks.
        if (!target.attrs().isEmpty() || !candidate.attrs().isEmpty()) {
            double s = attributeSimilarity(target, candidate);
            core += s * 0.40;
            weight += 0.40;
            why.append(String.format(", attrs=%.2f", s));
        }

        // Surrounding sentence — carries identity for elements that have none of their own.
        if (!target.context().isBlank() || !candidate.context().isBlank()) {
            double s = Similarity.strings(target.context(), candidate.context());
            core += s * 0.20;
            weight += 0.20;
            why.append(String.format(", context=%.2f", s));
        }

        double base = weight == 0 ? 0.0 : core / weight;

        // Volatile tie-breakers, worth at most 0.10 between them.
        double classSim = Similarity.tokens(target.classes(), candidate.classes());
        double idSim = Similarity.strings(target.id(), candidate.id());
        double bonus = 0.06 * classSim + 0.04 * idSim;
        why.append(String.format(", class=%.2f, id=%.2f", classSim, idSim));

        double total = Math.min(1.0, base * 0.90 + bonus);
        return new Scored(candidate, total, why.toString());
    }

    private static double attributeSimilarity(ElementDescriptor a, ElementDescriptor b) {
        Set<String> keys = new HashSet<>(a.attrs().keySet());
        keys.addAll(b.attrs().keySet());
        if (keys.isEmpty()) return 1.0;

        double sum = 0.0;
        double weight = 0.0;
        for (String key : keys) {
            // Human-authored attributes are the strongest evidence of identity.
            double w = switch (key) {
                case "aria-label", "placeholder", "data-testid", "data-test", "data-qa" -> 2.0;
                case "name", "type", "role" -> 1.5;
                default -> 1.0;
            };
            sum += w * Similarity.strings(a.attr(key), b.attr(key));
            weight += w;
        }
        return weight == 0 ? 0 : sum / weight;
    }
}
